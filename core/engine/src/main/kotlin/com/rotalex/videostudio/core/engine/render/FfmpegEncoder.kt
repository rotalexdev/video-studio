package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.FfmpegResult
import com.rotalex.videostudio.core.engine.audio.BinaryLocator
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import com.rotalex.videostudio.core.engine.audio.ProcessCommandRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/** Encode paths measured in strict-engine Phase 5; SEQUENCE is the pre-Phase-5 default. */
enum class EncodePath {
    SEQUENCE,
    STREAM_RGBA,
    STREAM_NV12,
    SEGMENTS,
}

/** Raw pipe pixel formats for streaming encode; RGBA carries alpha, NV12 does not. */
enum class RawPipeFormat(
    val pixFmt: String,
) {
    RGBA("rgba"),
    NV12("nv12"),
}

/** One chunk's segment input for the SEGMENTS path: CAS key, encoder label and source dir. */
data class SegmentUnit(
    val key: String,
    val encoderLabel: String,
    val chunkDir: Path,
)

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
    private val timeoutSeconds: Long = 1800,
    private val crf: Int = 18,
    private val preset: String = "medium",
    private val streamProcessFactory: (List<String>) -> Process = { command -> ProcessBuilder(command).start() },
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
        val command =
            listOf(
                (resolvedBinary ?: Path.of("ffmpeg")).toString(),
                "-y",
                "-framerate",
                "30",
                "-i",
                framesDir.resolve("%05d.png").toString(),
                "-i",
                narrationWav.toString(),
                "-c:v",
                "libx264",
                "-preset",
                preset,
                "-crf",
                crf.toString(),
                "-pix_fmt",
                "yuv420p",
                "-g",
                GOP_SIZE.toString(),
                "-c:a",
                "aac",
                "-b:a",
                "192k",
                "-ar",
                "48000",
                "-movflags",
                "+faststart",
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

    /** Encoder configuration label included in segment cache keys. */
    fun encoderLabel(): String = "libx264:$preset:crf$crf:g$GOP_SIZE:yuv420p"

    /**
     * Streaming encode (Phase 5 path a): decoded frames are piped
     * as rawvideo to one ffmpeg process — a single writer thread in
     * strict frame order, stderr drained asynchronously, and a
     * broken pipe fails the job (never a silently truncated MP4).
     */
    fun encodeStreaming(
        framesDir: Path,
        narrationWav: Path,
        output: Path,
        format: RawPipeFormat = RawPipeFormat.RGBA,
        dryRun: Boolean = false,
    ): FfmpegResult {
        require(Files.isDirectory(framesDir)) { "Frames directory not found: $framesDir" }
        require(Files.isRegularFile(narrationWav)) { "Narration file not found: $narrationWav" }
        val frames =
            framesDir
                .toFile()
                .listFiles { file -> file.name.endsWith(".png") }
                ?.sortedBy { it.name }
                .orEmpty()
        require(frames.isNotEmpty()) { "Frames directory has no PNGs: $framesDir" }
        val (width, height) =
            checkNotNull(pngDimensionsOrNull(frames.first().toPath())) {
                "invalid first frame PNG: ${frames.first().name}"
            }
        val command = streamingCommand(width, height, narrationWav, output, format)
        if (dryRun) {
            return FfmpegResult(command = command, output = output.toString(), executed = false)
        }
        check(resolvedBinary != null) { "ffmpeg binary not found on PATH or FFMPEG_BIN" }
        val process = streamProcessFactory(command)
        val stderrTail = drainStderr(process)
        val writerFailure = writeFrames(process, frames, format, width, height)
        val finished = awaitProcess(process, timeoutSeconds)
        stderrTail.join()
        if (writerFailure != null) {
            process.destroyForcibly()
            check(false) { "ffmpeg streaming broken pipe: ${writerFailure.message}" }
        }
        check(finished && process.exitValue() == 0) {
            "ffmpeg streaming encode failed (exit ${runCatching { process.exitValue() }.getOrNull()}): " +
                stderrTail.text().take(STDERR_DETAIL_CHARS)
        }
        check(Files.isRegularFile(output)) {
            "ffmpeg encoder reported success but output is missing: $output"
        }
        return FfmpegResult(command = command, output = output.toString(), executed = true)
    }

    private fun streamingCommand(
        width: Int,
        height: Int,
        narrationWav: Path,
        output: Path,
        format: RawPipeFormat,
    ): List<String> =
        listOf(
            (resolvedBinary ?: Path.of("ffmpeg")).toString(),
            "-y",
            "-f",
            "rawvideo",
            "-pix_fmt",
            format.pixFmt,
            "-s",
            "${width}x$height",
            "-r",
            "30",
            "-i",
            "pipe:0",
            "-i",
            narrationWav.toString(),
            "-map",
            "0:v:0",
            "-map",
            "1:a:0",
            "-c:v",
            "libx264",
            "-preset",
            preset,
            "-crf",
            crf.toString(),
            "-pix_fmt",
            "yuv420p",
            "-g",
            GOP_SIZE.toString(),
            "-c:a",
            "aac",
            "-b:a",
            "192k",
            "-ar",
            "48000",
            "-movflags",
            "+faststart",
            output.toString(),
        )

    /** Encodes one chunk directory to a closed-GOP segment MP4 (Phase 5 path b). */
    fun encodeSegment(
        chunkDir: Path,
        segmentOut: Path,
    ): FfmpegResult {
        require(Files.isDirectory(chunkDir)) { "Chunk directory not found: $chunkDir" }
        val binary =
            resolvedBinary ?: throw IllegalStateException("ffmpeg binary not found on PATH or FFMPEG_BIN")
        val command =
            listOf(
                binary.toString(),
                "-y",
                "-framerate",
                "30",
                "-i",
                chunkDir.resolve("frame-%03d.png").toString(),
                "-an",
                "-c:v",
                "libx264",
                "-preset",
                preset,
                "-crf",
                crf.toString(),
                "-pix_fmt",
                "yuv420p",
                "-g",
                GOP_SIZE.toString(),
                segmentOut.toString(),
            )
        val outcome = commandRunner.run(command)
        val detail = outcome.stderr.ifBlank { outcome.stdout }.trim()
        check(outcome.exitCode == 0) {
            "ffmpeg segment encode failed (exit ${outcome.exitCode}): ${detail.take(STDERR_DETAIL_CHARS)}"
        }
        check(Files.isRegularFile(segmentOut)) { "ffmpeg segment output missing: $segmentOut" }
        return FfmpegResult(command = command, output = segmentOut.toString(), executed = true)
    }

    /** Concatenates closed-GOP segments (stream copy) and muxes the narration WAV. */
    fun concatSegments(
        segments: List<Path>,
        narrationWav: Path,
        output: Path,
    ): FfmpegResult {
        require(segments.isNotEmpty()) { "concat needs at least one segment" }
        val binary =
            resolvedBinary ?: throw IllegalStateException("ffmpeg binary not found on PATH or FFMPEG_BIN")
        val listFile = Files.createTempFile("segments-", ".txt")
        try {
            val lines = segments.joinToString("\n") { "file '${it.toAbsolutePath()}'" } + "\n"
            Files.writeString(listFile, lines)
            val command =
                listOf(
                    binary.toString(),
                    "-y",
                    "-f",
                    "concat",
                    "-safe",
                    "0",
                    "-i",
                    listFile.toString(),
                    "-i",
                    narrationWav.toString(),
                    "-map",
                    "0:v:0",
                    "-map",
                    "1:a:0",
                    "-c:v",
                    "copy",
                    "-c:a",
                    "aac",
                    "-b:a",
                    "192k",
                    "-ar",
                    "48000",
                    "-movflags",
                    "+faststart",
                    output.toString(),
                )
            val outcome = commandRunner.run(command)
            val detail = outcome.stderr.ifBlank { outcome.stdout }.trim()
            check(outcome.exitCode == 0) {
                "ffmpeg concat failed (exit ${outcome.exitCode}): ${detail.take(STDERR_DETAIL_CHARS)}"
            }
            check(Files.isRegularFile(output)) { "ffmpeg concat output missing: $output" }
            return FfmpegResult(command = command, output = output.toString(), executed = true)
        } finally {
            Files.deleteIfExists(listFile)
        }
    }

    /**
     * Segments path: encodes (or reuses from [cache]) one closed-GOP
     * segment per unit, then concatenates with the narration.
     * Without a cache the segments are temporary and deleted after.
     */
    fun encodeSegments(
        units: List<SegmentUnit>,
        narrationWav: Path,
        output: Path,
        cache: ChunkContentCache? = null,
    ): FfmpegResult {
        require(units.isNotEmpty()) { "segments encode needs at least one unit" }
        val temporaries = mutableListOf<Path>()
        try {
            val segments =
                units.map { unit ->
                    val cached = cache?.getSegment(unit.key, unit.encoderLabel)
                    if (cached != null) {
                        cached
                    } else {
                        val target =
                            cache?.let { Files.createTempFile("segment-", ".mp4") }
                                ?: Files.createTempFile("segment-", ".mp4")
                        temporaries.add(target)
                        encodeSegment(unit.chunkDir, target)
                        cache?.putSegment(unit.key, unit.encoderLabel, target) ?: target
                    }
                }
            return concatSegments(segments, narrationWav, output)
        } finally {
            temporaries.forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }

    private companion object {
        const val GOP_SIZE: Int = 60

        fun locateDefaultBinary(): Path? =
            BinaryLocator.locate(
                "ffmpeg",
                configuredPath =
                    System
                        .getenv("FFMPEG_BIN")
                        ?.takeIf { it.isNotBlank() }
                        ?.let { Path.of(it) },
            )
    }
}

/** Writes decoded frames in order on the calling thread; returns the failure, if any. */
private const val STDERR_TAIL_BYTES: Int = 65_536
private const val STDERR_CHUNK_BYTES: Int = 8192
private const val STDERR_DETAIL_CHARS: Int = 200
private const val BYTES_PER_PIXEL_RGBA: Int = 4
private const val SHIFT_RED: Int = 16
private const val SHIFT_GREEN: Int = 8
private const val SHIFT_ALPHA: Int = 24
private const val CHANNEL_MASK: Int = 0xFF
private const val Y_OFFSET: Int = 16
private const val CHROMA_NEUTRAL: Int = 128
private const val BT601_SCALE: Int = 256
private const val BT601_Y_R: Int = 65
private const val BT601_Y_G: Int = 129
private const val BT601_Y_B: Int = 25
private const val BT601_U_R: Int = -37
private const val BT601_U_G: Int = -74
private const val BT601_U_B: Int = 112
private const val BT601_V_R: Int = 112
private const val BT601_V_G: Int = -94
private const val BT601_V_B: Int = -18
private const val NV12_NUMERATOR: Int = 3
private const val NV12_DENOMINATOR: Int = 2

private fun writeFrames(
    process: Process,
    frames: List<File>,
    format: RawPipeFormat,
    width: Int,
    height: Int,
): Throwable? {
    val out = process.outputStream
    var failure: Throwable? = null
    try {
        for (frame in frames) {
            val image = checkNotNull(ImageIO.read(frame)) { "unreadable frame PNG: ${frame.name}" }
            val bytes =
                when (format) {
                    RawPipeFormat.RGBA -> rgbaBytes(image, width, height)
                    RawPipeFormat.NV12 -> nv12Bytes(image, width, height)
                }
            out.write(bytes)
            out.flush()
        }
        out.close()
    } catch (error: IOException) {
        failure = error
    } catch (error: IllegalStateException) {
        failure = error
    }
    return failure
}

private fun rgbaBytes(
    image: java.awt.image.BufferedImage,
    width: Int,
    height: Int,
): ByteArray {
    val pixels = IntArray(width * height)
    image.getRGB(0, 0, width, height, pixels, 0, width)
    val bytes = ByteArray(width * height * BYTES_PER_PIXEL_RGBA)
    for (index in pixels.indices) {
        val argb = pixels[index]
        val offset = index * BYTES_PER_PIXEL_RGBA
        bytes[offset] = ((argb shr SHIFT_RED) and CHANNEL_MASK).toByte()
        bytes[offset + 1] = ((argb shr SHIFT_GREEN) and CHANNEL_MASK).toByte()
        bytes[offset + 2] = (argb and CHANNEL_MASK).toByte()
        bytes[offset + BYTES_PER_PIXEL_RGBA - 1] = ((argb ushr SHIFT_ALPHA) and CHANNEL_MASK).toByte()
    }
    return bytes
}

/** BT.601 limited-range RGB -> NV12 (Y plane + interleaved UV), matching swscale defaults. */
private fun nv12Bytes(
    image: java.awt.image.BufferedImage,
    width: Int,
    height: Int,
): ByteArray {
    val pixels = IntArray(width * height)
    image.getRGB(0, 0, width, height, pixels, 0, width)
    val bytes = ByteArray(width * height * NV12_NUMERATOR / NV12_DENOMINATOR)
    for (y in 0 until height) {
        for (x in 0 until width) {
            val argb = pixels[y * width + x]
            val r = (argb shr SHIFT_RED) and CHANNEL_MASK
            val g = (argb shr SHIFT_GREEN) and CHANNEL_MASK
            val b = argb and CHANNEL_MASK
            val yValue = Y_OFFSET + (BT601_Y_R * r + BT601_Y_G * g + BT601_Y_B * b) / BT601_SCALE
            bytes[y * width + x] = yValue.toByte()
            if (x % 2 == 0 && y % 2 == 0) {
                val uvOffset = width * height + (y / 2) * width + x
                val uValue =
                    CHROMA_NEUTRAL + (BT601_U_R * r + BT601_U_G * g + BT601_U_B * b) / BT601_SCALE
                val vValue =
                    CHROMA_NEUTRAL + (BT601_V_R * r + BT601_V_G * g + BT601_V_B * b) / BT601_SCALE
                bytes[uvOffset] = uValue.toByte()
                bytes[uvOffset + 1] = vValue.toByte()
            }
        }
    }
    return bytes
}

private fun awaitProcess(
    process: Process,
    timeoutSeconds: Long,
): Boolean =
    try {
        process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
    } catch (error: InterruptedException) {
        process.destroyForcibly()
        Thread.currentThread().interrupt()
        throw CancellationException("ffmpeg streaming interrupted")
    }

private fun drainStderr(process: Process): StderrDrain {
    val drain = StderrDrain()
    val thread =
        Thread {
            try {
                val buffer = ByteArray(STDERR_CHUNK_BYTES)
                while (true) {
                    val read = process.errorStream.read(buffer)
                    if (read < 0) break
                    drain.append(buffer, read)
                }
            } catch (error: IOException) {
                // Stream closed by process exit/destroy: tail already captured.
                drain.fail(error)
            }
        }
    thread.isDaemon = true
    thread.name = "ffmpeg-stderr"
    thread.start()
    drain.thread = thread
    return drain
}

private class StderrDrain {
    private val buffer = ByteArrayOutputStream()
    var thread: Thread? = null

    @Synchronized
    fun append(
        bytes: ByteArray,
        length: Int,
    ) {
        if (buffer.size() > STDERR_TAIL_BYTES) buffer.reset()
        buffer.write(bytes, 0, length)
    }

    @Synchronized
    fun fail(error: IOException) {
        buffer.write(("\n[drain: ${error.message}]").encodeToByteArray())
    }

    @Synchronized
    fun text(): String = buffer.toString()

    fun join() {
        thread?.join()
    }
}
