package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.ports.AccountStore
import com.rotalex.videostudio.core.engine.pipeline.PipelinePlanner
import com.rotalex.videostudio.core.engine.pipeline.PipelineRunner
import com.rotalex.videostudio.core.engine.pipeline.PipelineStepEvent
import com.rotalex.videostudio.core.engine.pipeline.PipelineStepExecutor
import com.rotalex.videostudio.core.engine.pipeline.PipelineStepWiring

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
    /** Epoch millis when the job was submitted; 0 for legacy records. */
    val createdAt: Long = 0,
    /** Job kind: [KIND_RENDER] for legacy records, [KIND_PIPELINE] for pipeline runs. */
    val kind: String = KIND_RENDER,
    /** Pipeline stages as submitted, for kind=pipeline jobs. */
    val stages: List<String> = emptyList(),
    /** Pipeline strict mode, for kind=pipeline jobs. */
    val strict: Boolean = false,
    /** Pipeline resume mode, for kind=pipeline jobs. */
    val resume: Boolean = false,
) {
    val terminal: Boolean
        get() = status == DONE || status == FAILED || status == CANCELLED

    companion object {
        const val QUEUED = "queued"
        const val RUNNING = "running"
        const val DONE = "done"
        const val FAILED = "failed"
        const val CANCELLED = "cancelled"
        const val KIND_RENDER = "render"
        const val KIND_PIPELINE = "pipeline"
    }
}

/**
 * Thrown by the progress callback of a job cancelled while
 * running: the abort point where the blocking runner hands
 * control back (fix-batch §2.3). [JobService.runJob] catches it
 * before the generic failure handler, so cancellation never
 * surfaces as `failed`.
 */
class JobCancelledException(
    jobId: String,
) : IllegalStateException("job cancelled: $jobId")

/**
 * Admission rejected because the waiting queue is at its cap
 * (fix-batch §2.4). Thrown by [JobService.submit] before
 * anything is persisted; the route maps it to `503`.
 */
class QueueFullException(
    val queued: Int,
    val max: Int,
) : IllegalStateException("job queue full: $queued queued (max $max)")

const val DEFAULT_LIST_LIMIT: Int = 100
const val MAX_LIST_LIMIT: Int = 500
const val DEFAULT_MAX_QUEUED_JOBS: Int = 32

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
    /** Owning job id for cancellation wiring (Phase 4); empty for pre-submission specs. */
    val jobId: String = "",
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
@Suppress("LongParameterList") // pre-existing collaborators plus admission/clock knobs
class JobService(
    private val workspaceRoot: Path,
    private val runner: RenderRunner,
    private val pollMillis: Long = 250,
    private val concurrency: Int = 1,
    private val remoteRunner: RenderRunner? = null,
    private val idFactory: () -> String = {
        "job-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12)
    },
    private val maxQueuedJobs: Int = DEFAULT_MAX_QUEUED_JOBS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val beforeRunningTransition: (() -> Unit)? = null,
    private val pipelineExecutors: (() -> Map<String, PipelineStepExecutor>)? = null,
    private val pipelineAccountStore: AccountStore? = null,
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

    // One lock serializes every job-state read-modify-write
    // (submit admission, cancel, progress, final transitions) so
    // state races resolve to whichever write lands first without
    // torn files (fix-batch §2.3 race rule).
    private val stateLock = Any()

    // Ids admitted and still waiting (not yet dequeued by a
    // worker). The waiting count is the admission source of
    // truth; it is never derived by scanning the jobs directory.
    private val waiting = mutableSetOf<String>()

    init {
        require(concurrency >= 1) { "concurrency must be >= 1: $concurrency" }
        require(maxQueuedJobs >= 1) { "maxQueuedJobs must be >= 1: $maxQueuedJobs" }
        Files.createDirectories(jobsDir)
        repeat(concurrency) {
            scope.launch {
                for (job in queue) {
                    synchronized(stateLock) { waiting.remove(job.id) }
                    runJob(job)
                }
            }
        }
        recoverPersistedJobs()
    }

    /**
     * Admits one render job. Admission is atomic under
     * [stateLock]: when [waiting] already holds [maxQueuedJobs]
     * jobs this throws [QueueFullException] **before** anything
     * is persisted, so a rejected submit never leaves a ghost
     * `job.json` behind.
     */
    fun submit(spec: RenderSpec): StudioJob {
        val id = idFactory()
        val job =
            StudioJob(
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
                createdAt = clock(),
            )
        admit(job)
        return job
    }

    /**
     * Admits one pipeline job under the same atomic admission
     * as [submit]: the queue cap rejects with
     * [QueueFullException] before anything is persisted.
     */
    fun submitPipeline(
        stages: List<String>,
        strict: Boolean,
        resume: Boolean,
    ): StudioJob {
        val job =
            StudioJob(
                id = idFactory(),
                slug = "pipeline",
                status = StudioJob.QUEUED,
                kind = StudioJob.KIND_PIPELINE,
                stages = stages,
                strict = strict,
                resume = resume,
                createdAt = clock(),
            )
        admit(job)
        return job
    }

    private fun admit(job: StudioJob) {
        synchronized(stateLock) {
            if (waiting.size >= maxQueuedJobs) {
                throw QueueFullException(queued = waiting.size, max = maxQueuedJobs)
            }
            save(job)
            waiting += job.id
        }
        queue.trySend(job)
    }

    /**
     * Lists persisted jobs, newest first (`createdAt`
     * descending, `id` descending tie-break), optionally
     * filtered by exact [status], then truncated to [limit].
     * Unreadable job files are skipped here — one corrupt
     * `job.json` must not fail the whole list — while [get]
     * keeps failing loud on that same file. Legacy records
     * without `createdAt` decode as 0 and sort oldest.
     */
    fun list(
        status: String? = null,
        limit: Int = DEFAULT_LIST_LIMIT,
    ): List<StudioJob> {
        if (!Files.isDirectory(jobsDir)) return emptyList()
        val persisted =
            Files.list(jobsDir).use { stream ->
                stream
                    .filter { Files.isDirectory(it) }
                    .map { it.fileName.toString() }
                    .sorted()
                    .toList()
                    .mapNotNull { id -> runCatching { get(id) }.getOrNull() }
            }
        val filtered = if (status == null) persisted else persisted.filter { it.status == status }
        return filtered
            .sortedWith(compareByDescending<StudioJob> { it.createdAt }.thenByDescending { it.id })
            .take(limit)
    }

    /**
     * Cancels one job and returns its resulting state: queued
     * jobs are marked `cancelled` and skipped when dequeued (the
     * runner never runs them); running jobs are marked
     * `cancelled` at once and the progress callback becomes the
     * abort point — the runner stops at its next progress report
     * or when the blocking call returns, whichever comes first.
     * Terminal jobs are returned unchanged (idempotent). Returns
     * null for unknown ids; malformed ids throw via [jobDir],
     * exactly like [get].
     *
     * Cancel does **not** promise to interrupt a runner stuck in
     * a single long blocking call that never reports progress:
     * the state already reads `cancelled`, and the worker slot
     * frees when that call returns.
     */
    fun cancel(id: String): StudioJob? =
        synchronized(stateLock) {
            val current = get(id) ?: return@synchronized null
            if (current.terminal) {
                current
            } else {
                val cancelled = current.copy(
                    status = StudioJob.CANCELLED,
                    message = "cancelled",
                )
                save(cancelled)
                cancelled
            }
        }

    private fun runJob(job: StudioJob) {
        if (job.kind == StudioJob.KIND_PIPELINE) {
            runPipelineJob(job)
        } else {
            runRenderJob(job)
        }
    }

    private fun runRenderJob(job: StudioJob) {
        val id = job.id
        val spec = job.toSpec()
        if (spec == null) {
            updateUnlessCancelled(id) {
                it.copy(
                    status = StudioJob.FAILED,
                    message = "failed",
                    error = "missing render spec in persisted job",
                )
            }
            return
        }
        try {
            beforeRunningTransition?.invoke()
            if (!markRunningUnlessCancelled(id)) return
            val activeRunner = if (spec.target == "colab") {
                remoteRunner
                    ?: throw IllegalStateException("target colab is not configured on this server")
            } else {
                runner
            }
            val artifacts = activeRunner.run(spec, jobDir(id).resolve("package")) { progress, message ->
                // Abort point: once cancelled, the next progress
                // report throws instead of writing, so a
                // progress-reporting runner stops cooperatively.
                if (get(id)?.status == StudioJob.CANCELLED) {
                    throw JobCancelledException(id)
                }
                updateIfRunning(id) {
                    it.copy(progress = progress.coerceIn(0.0, 1.0), message = message)
                }
            }
            updateUnlessCancelled(id) {
                it.copy(
                    status = StudioJob.DONE,
                    progress = 1.0,
                    message = "done",
                    artifacts = artifacts,
                )
            }
        } catch (cancelled: JobCancelledException) {
            // Cancellation, not failure: the persisted cancelled
            // state already won; nothing more is written.
            check(cancelled.message.orEmpty().contains(id)) { "cancelled job mismatch" }
        } catch (error: Throwable) {
            updateUnlessCancelled(id) {
                it.copy(
                    status = StudioJob.FAILED,
                    message = "failed",
                    error = error.message ?: error::class.simpleName,
                )
            }
        }
    }

    private fun runPipelineJob(job: StudioJob) {
        val id = job.id
        try {
            beforeRunningTransition?.invoke()
            if (!markRunningUnlessCancelled(id)) return
            val executors =
                pipelineExecutors?.invoke()
                    ?: PipelineStepWiring.build(
                        workspaceRoot,
                        pipelineAccountStore ?: FileAccountStore(workspaceRoot),
                    )
            val total = PipelinePlanner().plan(job.stages).size
            val hook = pipelineStepHook(id, total)
            val resumeTools =
                if (job.resume) {
                    PipelineStepWiring.readResumeTools(workspaceRoot)
                } else {
                    emptySet()
                }
            val report =
                PipelineRunner(executors).run(
                    job.stages,
                    strict = job.strict,
                    resumePassedTools = resumeTools,
                    stepHook = hook,
                )
            if (get(id)?.status == StudioJob.CANCELLED) return
            PipelineStepWiring.writeReport(workspaceRoot, report)
            val artifacts = copyPipelineReportArtifact(id)
            updateUnlessCancelled(id) {
                it.copy(
                    status = StudioJob.DONE,
                    progress = 1.0,
                    message = if (report.failures == 0) "done" else "done: ${report.failures} failed",
                    artifacts = artifacts,
                )
            }
        } catch (cancelled: JobCancelledException) {
            check(cancelled.message.orEmpty().contains(id)) { "cancelled job mismatch" }
        } catch (error: Throwable) {
            updateUnlessCancelled(id) {
                it.copy(
                    status = StudioJob.FAILED,
                    message = "failed",
                    error = error.message ?: error::class.simpleName,
                )
            }
        }
    }

    private fun pipelineStepHook(
        id: String,
        total: Int,
    ): (PipelineStepEvent) -> Unit =
        { event ->
            if (event.outcome == null && get(id)?.status == StudioJob.CANCELLED) {
                throw JobCancelledException(id)
            }
            val doneSteps = if (event.outcome == null) event.index else event.index + 1
            updateIfRunning(id) {
                it.copy(
                    progress = if (total == 0) 1.0 else doneSteps.toDouble() / total,
                    message = "${event.stage}/${event.tool}",
                )
            }
        }

    private fun copyPipelineReportArtifact(id: String): List<String> {
        val source = workspaceRoot.resolve("fabrica-guiones").resolve("reportes").resolve("pipeline.json")
        val packageDir = jobDir(id).resolve("package")
        Files.createDirectories(packageDir)
        Files.copy(source, packageDir.resolve("pipeline.json"), StandardCopyOption.REPLACE_EXISTING)
        return listOf("pipeline.json")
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
            jobId = id,
        )
    }

    /**
     * Restart recovery: persisted queued jobs re-enqueue in
     * directory order (even beyond the admission cap: they were
     * admitted by a previous session and must not be lost; new
     * submits reject until the waiting count drops below the
     * cap); jobs left `running` by a dead session are marked
     * failed instead of silently resuming mid-artifact;
     * persisted `cancelled` jobs are terminal and stay untouched.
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
            val job = runCatching { get(id) }.getOrNull()
            if (job != null && job.status == StudioJob.QUEUED) {
                synchronized(stateLock) { waiting += job.id }
                queue.trySend(job)
            } else if (job != null && job.status == StudioJob.RUNNING) {
                updateUnlessCancelled(job.id) {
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

    /**
     * Final-transition write under [stateLock]: a persisted
     * `cancelled` always wins, so a runner that returns normally
     * after cancellation cannot overwrite it with done/failed.
     */
    private fun updateUnlessCancelled(id: String, transform: (StudioJob) -> StudioJob) {
        synchronized(stateLock) {
            val current = get(id) ?: return@synchronized
            if (current.status != StudioJob.CANCELLED) save(transform(current))
        }
    }

    /**
     * Atomically transitions one job to `running` under
     * [stateLock] and reports whether the transition won:
     * false only when the persisted state was already
     * `cancelled`, in which case nothing is written. A
     * missing record writes nothing and reports true,
     * matching the previous fire-and-forget transition.
     */
    private fun markRunningUnlessCancelled(id: String): Boolean =
        synchronized(stateLock) {
            val current = get(id)
            val cancelled = current?.status == StudioJob.CANCELLED
            if (!cancelled && current != null) {
                save(current.copy(status = StudioJob.RUNNING, progress = 0.05, message = "starting"))
            }
            !cancelled
        }

    private fun updateIfRunning(id: String, transform: (StudioJob) -> StudioJob) {
        synchronized(stateLock) {
            val current = get(id) ?: return@synchronized
            if (current.status == StudioJob.RUNNING) save(transform(current))
        }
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
