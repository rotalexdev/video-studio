package com.rotalex.videostudio.studio.server

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * One studio render job (`jobs/<id>/job.json`, §14.6): the state
 * machine the jobs API reports and the web shell follows over SSE.
 */
@Serializable
data class StudioJob(
    val id: String,
    val slug: String,
    val status: String,
    val progress: Double = 0.0,
    val message: String = "",
    val artifacts: List<String> = emptyList(),
    val error: String? = null,
    val script: String? = null,
    val narration: String? = null,
    val draft: Boolean = false,
    val themeAccount: String? = null,
    val chunkSize: Int? = null,
    val density: Int? = null,
    val target: String = "local",
) {
    val terminal: Boolean
        get() = status == DONE || status == FAILED

    companion object {
        const val QUEUED = "queued"
        const val RUNNING = "running"
        const val DONE = "done"
        const val FAILED = "failed"
    }
}

/**
 * A validated render request: workspace-confined script and
 * narration paths plus the Phase 3 render knobs.
 */
data class RenderSpec(
    val slug: String,
    val script: Path,
    val narration: Path,
    val draft: Boolean = false,
    val themeAccount: String? = null,
    val chunkSize: Int? = null,
    val density: Int? = null,
    val target: String = "local",
)

/**
 * Executes one render, reporting progress and returning the
 * artifact names written into [packageDir].
 */
interface RenderRunner {
    fun run(
        spec: RenderSpec,
        packageDir: Path,
        onProgress: (Double, String) -> Unit,
    ): List<String>
}

/**
 * The `POST /api/render` body. `script` and `narration` may be
 * relative to the workspace root; absolute paths must stay inside
 * it.
 */
@Serializable
data class RenderRequest(
    val slug: String,
    val script: String,
    val narration: String,
    val draft: Boolean = false,
    val themeAccount: String? = null,
    val chunkSize: Int? = null,
    val density: Int? = null,
    val target: String? = null,
)

/**
 * Validates and resolves a [RenderRequest] against the workspace
 * root: the slug is lowercase, paths are normalized, must exist,
 * and may not escape the workspace.
 */
object RenderRequests {
    private val SLUG = Regex("[a-z0-9][a-z0-9-]*")

    fun resolve(workspaceRoot: Path, request: RenderRequest): RenderSpec {
        require(SLUG.matches(request.slug)) { "invalid slug: ${request.slug}" }
        val target = request.target ?: "local"
        require(target == "local" || target == "colab") { "invalid target: $target (expected local or colab)" }
        return RenderSpec(
            slug = request.slug,
            script = resolveInsideWorkspace(workspaceRoot, request.script, "script"),
            narration = resolveInsideWorkspace(workspaceRoot, request.narration, "narration"),
            draft = request.draft,
            themeAccount = request.themeAccount,
            chunkSize = request.chunkSize,
            density = request.density,
            target = target,
        )
    }

    /**
     * Resolves a relative or absolute path inside the workspace:
     * normalized, must exist, and may not escape the root.
     */
    fun resolveInsideWorkspace(workspaceRoot: Path, value: String, label: String): Path {
        require(value.isNotBlank()) { "$label is required" }
        val root = workspaceRoot.toAbsolutePath().normalize()
        val path = Path.of(value)
        val resolved = (if (path.isAbsolute) path else root.resolve(path)).normalize()
        require(resolved.startsWith(root)) { "$label is outside the workspace: $value" }
        require(Files.isRegularFile(resolved)) { "$label not found: $value" }
        return resolved
    }
}

/**
 * Owns job persistence, execution, progress polling, and artifact
 * lookup. The runner is injected so HTTP behavior is testable
 * without fast-compose; [LocalRenderRunner] plugs the Phase 3
 * pipeline in production.
 */
class JobService(
    private val workspaceRoot: Path,
    private val runner: RenderRunner,
    private val pollMillis: Long = 250,
    private val concurrency: Int = 1,
    private val remoteRunner: RenderRunner? = null,
    private val idFactory: () -> String = {
        "job-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12)
    },
) : AutoCloseable {
    private val supervisor = SupervisorJob()
    private val scope = CoroutineScope(supervisor + Dispatchers.Default)
    private val jobsDir = workspaceRoot.resolve("jobs")
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val queue = Channel<StudioJob>(Channel.UNLIMITED)

    init {
        require(concurrency >= 1) { "concurrency must be >= 1: $concurrency" }
        Files.createDirectories(jobsDir)
        repeat(concurrency) {
            scope.launch {
                for (job in queue) {
                    runJob(job)
                }
            }
        }
        recoverPersistedJobs()
    }

    fun submit(spec: RenderSpec): StudioJob {
        val id = idFactory()
        val job = StudioJob(
            id = id,
            slug = spec.slug,
            status = StudioJob.QUEUED,
            script = spec.script.toString(),
            narration = spec.narration.toString(),
            draft = spec.draft,
            themeAccount = spec.themeAccount,
            chunkSize = spec.chunkSize,
            density = spec.density,
            target = spec.target,
        )
        save(job)
        queue.trySend(job)
        return job
    }

    private fun runJob(job: StudioJob) {
        val id = job.id
        val spec = job.toSpec()
        if (spec == null) {
            update(id) {
                it.copy(
                    status = StudioJob.FAILED,
                    message = "failed",
                    error = "missing render spec in persisted job",
                )
            }
            return
        }
        try {
            update(id) { it.copy(status = StudioJob.RUNNING, progress = 0.05, message = "starting") }
            val activeRunner = if (spec.target == "colab") {
                remoteRunner
                    ?: throw IllegalStateException("target colab is not configured on this server")
            } else {
                runner
            }
            val artifacts = activeRunner.run(spec, jobDir(id).resolve("package")) { progress, message ->
                updateIfRunning(id) {
                    it.copy(progress = progress.coerceIn(0.0, 1.0), message = message)
                }
            }
            update(id) {
                it.copy(
                    status = StudioJob.DONE,
                    progress = 1.0,
                    message = "done",
                    artifacts = artifacts,
                )
            }
        } catch (error: Throwable) {
            update(id) {
                it.copy(
                    status = StudioJob.FAILED,
                    message = "failed",
                    error = error.message ?: error::class.simpleName,
                )
            }
        }
    }

    private fun StudioJob.toSpec(): RenderSpec? {
        val scriptPath = script ?: return null
        val narrationPath = narration ?: return null
        return RenderSpec(
            slug = slug,
            script = Path.of(scriptPath),
            narration = Path.of(narrationPath),
            draft = draft,
            themeAccount = themeAccount,
            chunkSize = chunkSize,
            density = density,
            target = target,
        )
    }

    /**
     * Restart recovery: persisted queued jobs re-enqueue in
     * directory order; jobs left `running` by a dead session are
     * marked failed instead of silently resuming mid-artifact.
     */
    private fun recoverPersistedJobs() {
        if (!Files.isDirectory(jobsDir)) return
        val ids = Files.list(jobsDir).use { stream ->
            stream
                .filter { Files.isDirectory(it) }
                .map { it.fileName.toString() }
                .sorted()
                .toList()
        }
        for (id in ids) {
            val job = runCatching { get(id) }.getOrNull() ?: continue
            when (job.status) {
                StudioJob.QUEUED -> queue.trySend(job)
                StudioJob.RUNNING -> update(job.id) {
                    it.copy(
                        status = StudioJob.FAILED,
                        message = "failed",
                        error = "interrupted by server restart",
                    )
                }
            }
        }
    }

    fun get(id: String): StudioJob? {
        val file = jobDir(id).resolve("job.json")
        return if (Files.isRegularFile(file)) read(file) else null
    }

    /**
     * Emits the current job state on change until it reaches a
     * terminal state; backs the SSE route.
     */
    fun events(id: String): Flow<StudioJob> = flow {
        var last: StudioJob? = null
        while (true) {
            val job = get(id) ?: return@flow
            if (job != last) {
                emit(job)
                last = job
            }
            if (job.terminal) return@flow
            delay(pollMillis)
        }
    }

    /**
     * Traversal-safe artifact lookup under `jobs/<id>/package/`;
     * null for missing or escaping paths.
     */
    fun artifact(id: String, name: String): Path? {
        val packageDir = jobDir(id).resolve("package").toAbsolutePath().normalize()
        val target = packageDir.resolve(name).normalize()
        return if (target.startsWith(packageDir) && Files.isRegularFile(target)) target else null
    }

    /**
     * Cancels background renders and waits for their current write
     * to finish; tests call it before their temp directory cleanup.
     */
    override fun close() = runBlocking { supervisor.cancelAndJoin() }

    private fun jobDir(id: String): Path {
        require(JOB_ID.matches(id)) { "Invalid job id: $id" }
        return jobsDir.resolve(id)
    }

    private fun update(id: String, transform: (StudioJob) -> StudioJob) {
        val current = get(id) ?: return
        save(transform(current))
    }

    private fun updateIfRunning(id: String, transform: (StudioJob) -> StudioJob) {
        val current = get(id) ?: return
        if (current.status == StudioJob.RUNNING) save(transform(current))
    }

    private fun save(job: StudioJob) {
        val dir = jobDir(job.id)
        Files.createDirectories(dir)
        val target = dir.resolve("job.json")
        // Windows blocks MoveFileEx while a reader holds the target
        // without delete sharing; SSE polls read continuously, so
        // retry briefly instead of failing the job coroutine.
        val temp = dir.resolve("job.json.${UUID.randomUUID().toString().take(8)}.tmp")
        Files.writeString(temp, json.encodeToString(job) + "\n")
        var attempt = 0
        while (true) {
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                return
            } catch (error: java.nio.file.AccessDeniedException) {
                attempt++
                if (attempt >= 40) throw error
                Thread.sleep(10)
            }
        }
    }

    private fun read(file: Path): StudioJob = try {
        json.decodeFromString<StudioJob>(Files.readString(file))
    } catch (error: Exception) {
        throw IllegalStateException("Unreadable job file: ${file.fileName}: ${error.message}", error)
    }

    companion object {
        val JOB_ID = Regex("[a-z0-9][a-z0-9-]*")
    }
}
