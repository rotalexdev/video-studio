package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.BenchFingerprint
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicLong

/**
 * Collects the hardware/software fingerprint of a bench baseline
 * (strict-engine Phase 2). Missing ffmpeg is an explicit bench
 * failure here — never a silent empty version string.
 */
object BenchFingerprintCollector {
    fun collect(
        fastComposeBin: Path?,
        ffmpegBin: Path?,
        runner: CommandRunner,
        sampleRoot: Path,
    ): BenchFingerprint {
        check(ffmpegBin != null) { "bench requires an ffmpeg binary (PATH or FFMPEG_BIN)" }
        val version =
            runner.run(listOf(ffmpegBin.toString(), "-version"))
        check(version.exitCode == 0 && version.stdout.isNotBlank()) {
            "bench requires a working ffmpeg binary at $ffmpegBin (-version failed)"
        }
        return BenchFingerprint(
            cpuModel = cpuModel(),
            ramBytes = ramBytes(),
            swapBytes = swapBytes(),
            filesystem = fsType(sampleRoot),
            kernel = "${System.getProperty("os.name")} ${System.getProperty("os.version")}",
            jdkVersion = System.getProperty("java.version") ?: "unknown",
            fastComposeSha256 =
                if (fastComposeBin != null && Files.isRegularFile(fastComposeBin)) {
                    sha256Hex(Files.readAllBytes(fastComposeBin))
                } else {
                    null
                },
            ffmpegVersion = version.stdout.lineSequence().first(),
            encoderThreads = "auto:${Runtime.getRuntime().availableProcessors()}",
            maxHeapBytes = Runtime.getRuntime().maxMemory(),
            osName = System.getProperty("os.name") ?: "unknown",
            osArch = System.getProperty("os.arch") ?: "unknown",
        )
    }

    private fun cpuModel(): String {
        val info = Path.of("/proc/cpuinfo")
        if (Files.isRegularFile(info)) {
            for (line in Files.readString(info).lineSequence()) {
                if (line.startsWith("model name")) {
                    return line.substringAfter(":").trim().ifEmpty { "unknown" }
                }
            }
        }
        return System.getProperty("os.arch") ?: "unknown"
    }

    private fun ramBytes(): Long {
        val meminfo = Path.of("/proc/meminfo")
        val line =
            if (Files.isRegularFile(meminfo)) {
                Files.readString(meminfo).lineSequence().firstOrNull { it.startsWith("MemTotal:") }
            } else {
                null
            }
        val kb = line?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull() ?: 0
        return kb * KB_TO_BYTES
    }

    private fun swapBytes(): Long = memInfoKb("SwapTotal:") * KB_TO_BYTES

    private fun memInfoKb(key: String): Long {
        val meminfo = Path.of("/proc/meminfo")
        val line =
            if (Files.isRegularFile(meminfo)) {
                Files.readString(meminfo).lineSequence().firstOrNull { it.startsWith(key) }
            } else {
                null
            }
        return line?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull() ?: 0
    }

    private fun fsType(dir: Path): String = runCatching { Files.getFileStore(dir).type() }.getOrNull() ?: "unknown"

    private const val KB_TO_BYTES: Long = 1024
}

/**
 * Peak RSS of the current process tree (self + descendants,
 * which include the fast-compose child), sampled from /proc
 * while [block] runs. Returns null off Linux or when nothing
 * was measurable — declared, never fabricated as zero.
 */
object ProcessTreeMemory {
    fun measurePeak(block: () -> Unit): Long? {
        if (!Files.isDirectory(Path.of("/proc"))) return null
        val peak = AtomicLong(0)
        val sampler =
            Thread {
                while (!Thread.currentThread().isInterrupted) {
                    val total = currentTreeRssBytes()
                    peak.accumulateAndGet(total) { current, sampled -> maxOf(current, sampled) }
                    try {
                        Thread.sleep(SAMPLE_INTERVAL_MS)
                    } catch (error: InterruptedException) {
                        Thread.currentThread().interrupt()
                    }
                }
            }
        sampler.isDaemon = true
        sampler.start()
        try {
            block()
        } finally {
            sampler.interrupt()
            sampler.join()
        }
        return peak.get().takeIf { it > 0 }
    }

    private fun currentTreeRssBytes(): Long {
        val self = ProcessHandle.current()
        val pids = self.descendants().map { it.pid() }.toList() + self.pid()
        return pids.sumOf { pidRssBytes(it) }
    }

    private fun pidRssBytes(pid: Long): Long {
        val status = Path.of("/proc/$pid/status")
        val line =
            if (Files.isRegularFile(status)) {
                Files.readString(status).lineSequence().firstOrNull { it.startsWith("VmRSS:") }
            } else {
                null
            }
        val kb = line?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull() ?: 0
        return kb * KB_TO_BYTES
    }

    private const val SAMPLE_INTERVAL_MS: Long = 50
    private const val KB_TO_BYTES: Long = 1024
}
