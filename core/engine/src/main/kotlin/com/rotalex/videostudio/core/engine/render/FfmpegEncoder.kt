package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.FfmpegResult
import com.rotalex.videostudio.core.engine.audio.BinaryLocator
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import com.rotalex.videostudio.core.engine.audio.ProcessCommandRunner
import java.nio.file.Files
import java.nio.file.Path

/**
 * Single-pass ffmpeg encoder (PLAN §13.7): `%05d.png` frames plus the
 * narration WAV become one H.264/AAC MP4 (`yuv420p` mandatory, 48 kHz
 * AAC). A dry run returns the exact command without executing it.
 *
 * No `-shortest` (strict-engine Phase 1): a narration/video duration
 * mismatch must surface as an explicit pre-render or QA error, never
 * as silent truncation of either stream.
 */
class FfmpegEncoder(
    binary: Path? = locateDefaultBinary(),
    runner: CommandRunner? = null,
    timeoutSeconds: Long = 1800,
    private val crf: Int = 18,
    private val preset: String = "medium",
) {
    private val resolvedBinary: Path? = binary
    private val commandRunner: CommandRunner = runner ?: ProcessCommandRunner(timeoutSeconds)

    /** Resolved encoder binary for render instrumentation; null when unresolved. */
    fun binaryPath(): Path? = resolvedBinary

    fun encode(
        framesDir: Path,
        narrationWav: Path,
        output: Path,
        dryRun: Boolean = false,
    ): FfmpegResult {
        require(Files.isDirectory(framesDir)) { "Frames directory not found: $framesDir" }
        require(Files.isRegularFile(narrationWav)) { "Narration file not found: $narrationWav" }
        val command = listOf(
            (resolvedBinary ?: Path.of("ffmpeg")).toString(),
            "-y",
            "-framerate", "30",
            "-i", framesDir.resolve("%05d.png").toString(),
            "-i", narrationWav.toString(),
            "-c:v", "libx264",
            "-preset", preset,
            "-crf", crf.toString(),
            "-pix_fmt", "yuv420p",
            "-g", "60",
            "-c:a", "aac",
            "-b:a", "192k",
            "-ar", "48000",
            "-movflags", "+faststart",
            output.toString(),
        )
        if (dryRun) {
            return FfmpegResult(command = command, output = output.toString(), executed = false)
        }
        resolvedBinary
            ?: throw IllegalStateException("ffmpeg binary not found on PATH or FFMPEG_BIN")
        val outcome = commandRunner.run(command)
        if (outcome.exitCode != 0) {
            val detail = outcome.stderr.ifBlank { outcome.stdout }.trim()
            throw IllegalStateException(
                "ffmpeg encode failed (exit ${outcome.exitCode}): ${detail.take(200)}",
            )
        }
        if (!Files.isRegularFile(output)) {
            throw IllegalStateException(
                "ffmpeg encoder reported success but output is missing: $output",
            )
        }
        return FfmpegResult(command = command, output = output.toString(), executed = true)
    }

    private companion object {
        fun locateDefaultBinary(): Path? = BinaryLocator.locate(
            "ffmpeg",
            configuredPath = System.getenv("FFMPEG_BIN")
                ?.takeIf { it.isNotBlank() }
                ?.let { Path.of(it) },
        )
    }
}
