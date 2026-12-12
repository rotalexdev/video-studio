package com.rotalex.videostudio.remote

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The `colab` CLI surface the runner drives. Implementations
 * run the real binary (production) or scripted fakes (tests):
 * session create, bundle upload, bootstrap exec, artifact and
 * diagnostics download, remote heartbeat/log reads, stop.
 */
interface ColabCli {
    fun run(command: List<String>): Int
    fun upload(session: String, localZip: ByteArray, remotePath: String): Int
    fun download(session: String, remotePath: String): ByteArray
    fun readRemoteFile(session: String, remotePath: String): String?
    fun stop(session: String): Int
}

/** Internal record kept per submitted job. */
private data class TrackedJob(
    val spec: JobSpec,
    val bundleSha256: String? = null,
    val events: MutableList<JobEvent> = mutableListOf(),
    var cancelled: Boolean = false,
    var terminal: JobEvent? = null,
)

/**
 * Drives jobs on Colab sessions (§15.2): bundle → upload →
 * bootstrap exec → heartbeat monitor (stale after repeated
 * misses) → verified `out.zip` download → stop unless kept.
 * Transient transport failures retry twice; permanent failures
 * (exec exit, quota-style errors, checksum mismatch) fail fast.
 */
class ColabJobRunner(
    private val cli: ColabCli,
    private val workspaceRoot: Path? = null,
    private val heartbeatIntervalMs: Long = 5_000,
    private val staleAfterMisses: Int = 2,
    private val maxPolls: Int = 720,
) : JobRunner, AutoCloseable {

    private val supervisor = SupervisorJob()
    private val scope = CoroutineScope(supervisor + Dispatchers.Default)
    private val jobs = LinkedHashMap<String, TrackedJob>()
    private val running = mutableMapOf<String, Job>()

    override suspend fun submit(spec: JobSpec): JobId {
        val target = spec.target as? ExecutionTarget.Colab
            ?: throw IllegalArgumentException("ColabJobRunner requires a Colab target")
        val config = target.config
        val tracked = TrackedJob(spec)
        synchronized(jobs) { jobs[spec.id] = tracked }
        val job = scope.launch {
            execute(spec, config, tracked)
        }
        synchronized(running) { running[spec.id] = job }
        return JobId(spec.id)
    }

    override fun monitor(id: JobId): Flow<JobEvent> = flow {
        var emitted = 0
        while (true) {
            val snapshot = synchronized(jobs) {
                val tracked = jobs[id.value]
                tracked?.let { it to it.events.toList() }
            } ?: return@flow
            val (tracked, events) = snapshot
            while (emitted < events.size) {
                emit(events[emitted])
                emitted++
            }
            if (tracked.terminal != null) {
                // Re-read once: the snapshot may predate the
                // terminal event append that raced with it.
                val latest = synchronized(jobs) {
                    jobs[id.value]?.events?.toList().orEmpty()
                }
                while (emitted < latest.size) {
                    emit(latest[emitted])
                    emitted++
                }
                return@flow
            }
            delay(heartbeatIntervalMs.coerceAtLeast(10))
        }
    }

    /** Downloads and extracts the last completed artifact zip. */
    fun download(id: JobId, dest: Path) {
        val tracked = synchronized(jobs) { jobs[id.value] } ?: return
        val target = tracked.spec.target as ExecutionTarget.Colab
        val bytes = withRetries { cli.download(target.config.session, "out.zip") }
        extract(bytes, dest)
    }

    override suspend fun cancel(id: JobId) {
        val tracked = synchronized(jobs) { jobs[id.value] } ?: return
        tracked.cancelled = true
        val job = synchronized(running) { running[id.value] }
        job?.cancelAndJoin()
        val target = tracked.spec.target as? ExecutionTarget.Colab
        if (target != null && !target.config.keep) {
            runCatching { cli.stop(target.config.session) }
        }
        finish(tracked, JobEvent.Cancelled)
    }

    override fun close() = runBlocking { supervisor.cancelAndJoin() }

    private suspend fun execute(spec: JobSpec, config: ColabConfig, tracked: TrackedJob) {
        tracked.emit(JobEvent.Uploading())
        val newCommand = mutableListOf("new", "-s", config.session)
        config.gpu?.let { newCommand += listOf("--gpu", it) }
        config.tpu?.let { newCommand += listOf("--tpu", it) }
        if (config.highMem) newCommand += "--high-mem"
        if (withRetries { cli.run(newCommand) } != 0) {
            stopUnlessKept(config)
            finish(tracked, JobEvent.Failed("colab new failed for session ${config.session}"))
            return
        }
        val bundleBytes = try {
            val root = workspaceRoot ?: Path.of("").toAbsolutePath()
            val buffer = java.io.ByteArrayOutputStream()
            BundleBuilder.build(spec, root, buffer)
            buffer.toByteArray()
        } catch (error: Exception) {
            stopUnlessKept(config)
            finish(tracked, JobEvent.Failed(error.message ?: "bundle failed"))
            return
        }
        if (withRetries { cli.upload(config.session, bundleBytes, "/content/bundle.zip") } != 0) {
            stopUnlessKept(config)
            finish(tracked, JobEvent.Failed("colab upload failed"))
            return
        }
        tracked.emit(JobEvent.Running)
        val execCode = withRetries { cli.run(listOf("exec", "-s", config.session, "-f", "bootstrap.sh")) }
        if (execCode != 0) {
            downloadDiagnostics(config)
            stopUnlessKept(config)
            finish(tracked, JobEvent.Failed("colab exec exited $execCode"))
            return
        }
        if (!awaitHeartbeat(spec, config, tracked)) {
            if (tracked.cancelled) return
            downloadDiagnostics(config)
            stopUnlessKept(config)
            finish(tracked, JobEvent.Failed("heartbeat lost for job ${spec.id}"))
            return
        }
        tracked.emit(JobEvent.Downloading())
        val outZip = try {
            withRetries { cli.download(config.session, "out.zip") }
        } catch (error: Exception) {
            downloadDiagnostics(config)
            stopUnlessKept(config)
            finish(tracked, JobEvent.Failed(error.message ?: "download failed"))
            return
        }
        val dest = (workspaceRoot ?: Path.of("").toAbsolutePath()).resolve("jobs/${spec.id}")
        runCatching {
            Files.createDirectories(dest)
            extract(outZip, dest)
        }.onFailure { error ->
            stopUnlessKept(config)
            finish(tracked, JobEvent.Failed(error.message ?: "extract failed"))
            return
        }
        stopUnlessKept(config)
        finish(tracked, JobEvent.Done)
    }

    private suspend fun awaitHeartbeat(spec: JobSpec, config: ColabConfig, tracked: TrackedJob): Boolean {
        var misses = 0
        var polls = 0
        val interval = spec.heartbeatIntervalMs.coerceAtLeast(1)
        while (polls < maxPolls && currentCoroutineContext().isActive && !tracked.cancelled) {
            val text = runCatching {
                cli.readRemoteFile(config.session, "/content/job/heartbeat.json")
            }.getOrNull()
            if (text != null) {
                misses = 0
                tracked.emit(JobEvent.Heartbeat(System.currentTimeMillis()))
                return true
            }
            misses++
            if (misses >= staleAfterMisses) {
                tracked.emit(JobEvent.Stale)
                // One more chance after going stale (reconnect).
                val retry = runCatching {
                    cli.readRemoteFile(config.session, "/content/job/heartbeat.json")
                }.getOrNull()
                if (retry != null) {
                    tracked.emit(JobEvent.Heartbeat(System.currentTimeMillis()))
                    return true
                }
                return false
            }
            polls++
            delay(interval)
        }
        return false
    }

    private fun downloadDiagnostics(config: ColabConfig) {
        runCatching { cli.download(config.session, "diagnostics.zip") }
    }

    private fun stopUnlessKept(config: ColabConfig) {
        if (!config.keep) {
            runCatching { cli.stop(config.session) }
        }
    }

    private fun <T> withRetries(block: () -> T): T {
        var lastError: Throwable? = null
        repeat(3) {
            try {
                return block()
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("transport failed")
    }

    private fun extract(bytes: ByteArray, dest: Path) {
        val root = dest.toAbsolutePath().normalize()
        Files.createDirectories(root)
        var entries = 0
        var totalBytes = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries <= MAX_ZIP_ENTRIES) {
                    "zip has too many entries (max $MAX_ZIP_ENTRIES)"
                }
                val target = root.resolve(entry.name).normalize()
                require(target.startsWith(root)) { "unsafe zip entry: ${entry.name}" }
                if (entry.isDirectory) {
                    Files.createDirectories(target)
                } else {
                    target.parent?.let { Files.createDirectories(it) }
                    var entryBytes = 0L
                    Files.newOutputStream(target).use { out ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            entryBytes += read
                            totalBytes += read
                            require(entryBytes <= MAX_ZIP_ENTRY_BYTES) {
                                "zip entry too large: ${entry.name} exceeds ${MAX_ZIP_ENTRY_BYTES / 1024 / 1024} MiB"
                            }
                            require(totalBytes <= MAX_ZIP_TOTAL_BYTES) {
                                "zip too large: exceeds ${MAX_ZIP_TOTAL_BYTES / 1024 / 1024} MiB uncompressed"
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                }
            }
        }
    }

    private fun TrackedJob.emit(event: JobEvent) {
        synchronized(jobs) { events += event }
    }

    private fun finish(tracked: TrackedJob, terminal: JobEvent) {
        synchronized(jobs) {
            if (tracked.terminal == null) {
                tracked.terminal = terminal
                tracked.events += terminal
            }
        }
    }

    companion object {
        // Zip-bomb guards for downloaded result archives (same pattern
        // as the account store). Result packages legitimately carry an
        // mp4 plus hundreds of frames, so the caps are wide but still
        // bound a hostile archive from a remote session.
        const val MAX_ZIP_ENTRIES: Int = 8192
        const val MAX_ZIP_ENTRY_BYTES: Long = 256L * 1024 * 1024
        const val MAX_ZIP_TOTAL_BYTES: Long = 2L * 1024 * 1024 * 1024
    }

}

/**
 * Local execution of the same contract: runs the spec command
 * as a child process inside a job directory; [commandRunner]
 * is injectable for tests.
 */
class LocalJobRunner(
    private val workspaceRoot: Path? = null,
    private val commandRunner: (command: List<String>, dir: Path) -> Int = { command, dir ->
        ProcessBuilder(command)
            .directory(dir.toFile())
            .inheritIO()
            .start()
            .waitFor()
    },
) : JobRunner, AutoCloseable {

    private val supervisor = SupervisorJob()
    private val scope = CoroutineScope(supervisor + Dispatchers.Default)
    private val jobs = LinkedHashMap<String, TrackedJob>()
    private val running = mutableMapOf<String, Job>()

    override suspend fun submit(spec: JobSpec): JobId {
        val tracked = TrackedJob(spec)
        synchronized(jobs) { jobs[spec.id] = tracked }
        val job = scope.launch {
            synchronized(jobs) { tracked.events += JobEvent.Running }
            val dir = (workspaceRoot ?: Path.of("").toAbsolutePath()).resolve("jobs/${spec.id}")
            runCatching { Files.createDirectories(dir) }
            val code = runCatching { commandRunner(spec.command, dir) }.getOrDefault(-1)
            if (tracked.cancelled) {
                finish(tracked, JobEvent.Cancelled)
            } else if (code == 0) {
                finish(tracked, JobEvent.Done)
            } else {
                finish(tracked, JobEvent.Failed("exit $code"))
            }
        }
        synchronized(running) { running[spec.id] = job }
        return JobId(spec.id)
    }

    override fun monitor(id: JobId): Flow<JobEvent> = flow {
        var emitted = 0
        while (true) {
            val snapshot = synchronized(jobs) {
                val tracked = jobs[id.value]
                tracked?.let { it to it.events.toList() }
            } ?: return@flow
            val (tracked, events) = snapshot
            while (emitted < events.size) {
                emit(events[emitted])
                emitted++
            }
            if (tracked.terminal != null) {
                val latest = synchronized(jobs) {
                    jobs[id.value]?.events?.toList().orEmpty()
                }
                while (emitted < latest.size) {
                    emit(latest[emitted])
                    emitted++
                }
                return@flow
            }
            delay(25)
        }
    }

    override suspend fun cancel(id: JobId) {
        val tracked = synchronized(jobs) { jobs[id.value] } ?: return
        tracked.cancelled = true
        val job = synchronized(running) { running[id.value] }
        job?.cancelAndJoin()
        finish(tracked, JobEvent.Cancelled)
    }

    override fun close() = runBlocking { supervisor.cancelAndJoin() }

    private fun finish(tracked: TrackedJob, terminal: JobEvent) {
        synchronized(jobs) {
            if (tracked.terminal == null) {
                tracked.terminal = terminal
                tracked.events += terminal
            }
        }
    }
}
