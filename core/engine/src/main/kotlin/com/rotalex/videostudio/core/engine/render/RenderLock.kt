package com.rotalex.videostudio.core.engine.render

import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path

/** Outcome of acquiring the render lock: a recovery warning when a stale lock was taken over. */
data class LockAcquisition(
    val recoveredWarning: String? = null,
)

/**
 * Atomic per-package render lock (strict-engine Phase 1).
 *
 * Acquisition is `Files.createFile` (atomic create-or-fail), so
 * two racing renders cannot both enter. The lock records
 * `pid=<pid> started=<epochMs> slug=<slug>`; a pre-existing lock
 * is stale — and recovered with a reported warning — when its
 * pid is dead, or when it is older than [MAX_LOCK_AGE_MS] even
 * if the pid still lives. Live locks and legacy/unparseable
 * lock files abort untouched: their owner may be a long render.
 */
object RenderLock {
    const val MAX_LOCK_AGE_MS: Long = 24L * 60L * 60L * 1000L
    private const val MS_PER_SECOND: Long = 1000L

    fun acquire(
        lockPath: Path,
        slug: String,
        pid: Long,
        nowMs: Long,
        pidAlive: (Long) -> Boolean,
    ): LockAcquisition {
        val content = "pid=$pid started=$nowMs slug=$slug\n"
        if (tryCreate(lockPath, content)) return LockAcquisition()
        val existing = runCatching { Files.readString(lockPath) }.getOrNull().orEmpty()
        check(isStale(existing, nowMs, pidAlive)) {
            "Render already in progress (lock exists): $lockPath"
        }
        val warning = recoveryWarning(existing, nowMs, lockPath)
        Files.deleteIfExists(lockPath)
        check(tryCreate(lockPath, content)) {
            "Render already in progress (lock exists): $lockPath"
        }
        return LockAcquisition(recoveredWarning = warning)
    }

    // The FileAlreadyExistsException IS the handled outcome (false = lock taken), never swallowed silently.
    @Suppress("SwallowedException")
    private fun tryCreate(
        lockPath: Path,
        content: String,
    ): Boolean =
        try {
            Files.createFile(lockPath)
            Files.writeString(lockPath, content)
            true
        } catch (error: FileAlreadyExistsException) {
            false
        }

    private fun isStale(
        content: String,
        nowMs: Long,
        pidAlive: (Long) -> Boolean,
    ): Boolean {
        val fields = parse(content)
        val pid = fields["pid"]?.toLongOrNull() ?: return false
        val started = fields["started"]?.toLongOrNull()
        return !pidAlive(pid) || (started != null && nowMs - started > MAX_LOCK_AGE_MS)
    }

    private fun recoveryWarning(
        content: String,
        nowMs: Long,
        lockPath: Path,
    ): String {
        val fields = parse(content)
        val started = fields["started"]?.toLongOrNull()
        val ageSeconds = started?.let { ((nowMs - it) / MS_PER_SECOND).coerceAtLeast(0L) }
        return "Recovered stale render lock (pid ${fields["pid"] ?: "?"}, " +
            "age ${ageSeconds ?: "?"}s) at $lockPath"
    }

    private fun parse(content: String): Map<String, String> =
        content
            .trim()
            .split(Regex("\\s+"))
            .mapNotNull { token ->
                val parts = token.split("=", limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }.toMap()
}
