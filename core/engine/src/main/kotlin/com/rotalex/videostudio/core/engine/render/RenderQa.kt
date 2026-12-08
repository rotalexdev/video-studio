package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.RenderQaItem
import com.rotalex.videostudio.core.domain.RenderQaReport
import com.rotalex.videostudio.core.engine.audio.BinaryLocator
import com.rotalex.videostudio.core.engine.audio.CommandOutcome
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import com.rotalex.videostudio.core.engine.audio.ProcessCommandRunner
import com.rotalex.videostudio.core.engine.audio.WavAnalyzer
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.longOrNull

/**
 * Render QA gate (PLAN §13.8) with the legacy farmrender thresholds:
 * duration within 0.05 s of the narration, audio duration within
 * 0.2 s, healthy bitrate (300 kb/s–40 Mb/s), AAC 48 kHz, exact fps,
 * frame count, clean full decode, and audible mean volume.
 */
class RenderQa(
    ffprobeBinary: Path? = locateDefaultBinary("ffprobe", "FFPROBE_BIN"),
    ffmpegBinary: Path? = locateDefaultBinary("ffmpeg", "FFMPEG_BIN"),
    runner: CommandRunner? = null,
    timeoutSeconds: Long = 300,
) {
    private val resolvedFfprobe: Path? = ffprobeBinary
    private val resolvedFfmpeg: Path? = ffmpegBinary
    private val commandRunner: CommandRunner = runner ?: ProcessCommandRunner(timeoutSeconds)

    fun verify(
        mp4: Path,
        narrationWav: Path,
        expectedFrames: Int,
        slug: String,
        expectedWidth: Int = 1080,
        expectedHeight: Int = 1920,
        expectedFps: Int = 30,
    ): RenderQaReport {
        val ffprobe = resolvedFfprobe
            ?: throw IllegalStateException("ffprobe binary not found on PATH or FFPROBE_BIN")
        val ffmpeg = resolvedFfmpeg
            ?: throw IllegalStateException("ffmpeg binary not found on PATH or FFMPEG_BIN")
        require(Files.isRegularFile(mp4)) { "MP4 file not found: $mp4" }
        require(Files.isRegularFile(narrationWav)) { "Narration file not found: $narrationWav" }

        val narrationDuration = WavAnalyzer().analyze(narrationWav).durationS
        val probeOutcome = commandRunner.run(
            listOf(
                ffprobe.toString(),
                "-v", "error",
                "-print_format", "json",
                "-show_format", "-show_streams",
                mp4.toString(),
            ),
        )
        if (probeOutcome.exitCode != 0) {
            val detail = probeOutcome.stderr.ifBlank { probeOutcome.stdout }.trim()
            throw IllegalStateException(
                "ffprobe failed (exit ${probeOutcome.exitCode}): ${detail.take(200)}",
            )
        }
        val root = try {
            Json.parseToJsonElement(probeOutcome.stdout) as? JsonObject
        } catch (error: SerializationException) {
            null
        } ?: throw IllegalStateException("ffprobe failed: unreadable JSON output")

        val streams = root["streams"]?.jsonArray.orEmpty()
        val video = streams.firstOrNull { stream ->
            (stream as? JsonObject).stringField("codec_type") == "video"
        } as? JsonObject ?: throw IllegalStateException("ffprobe output has no video stream")
        val audio = streams.firstOrNull { stream ->
            (stream as? JsonObject).stringField("codec_type") == "audio"
        } as? JsonObject ?: throw IllegalStateException("ffprobe output has no audio stream")
        val format = root["format"] as? JsonObject

        val items = mutableListOf<RenderQaItem>()
        fun check(name: String, ok: Boolean, detail: String) {
            items += RenderQaItem(name = name, ok = ok, detail = detail)
        }

        val videoCodec = video.stringField("codec_name")
        check("video codec h264", videoCodec == "h264", videoCodec)

        val frameRate = video.stringField("r_frame_rate")
        check("fps exact", frameRate == "$expectedFps/1", frameRate)

        val nbFramesRaw = video.stringField("nb_frames")
        val nbFrames = nbFramesRaw.toIntOrNull() ?: 0
        check("nb_frames", nbFrames == expectedFrames, nbFramesRaw.ifEmpty { "0" })

        val videoDuration = video.doubleField("duration") ?: 0.0
        check(
            "duration",
            abs(videoDuration - narrationDuration) < 0.05,
            video.stringField("duration"),
        )

        val width = video.intField("width") ?: 0
        val height = video.intField("height") ?: 0
        check(
            "resolution",
            width == expectedWidth && height == expectedHeight,
            "${width}x$height",
        )

        val bitRate = format.longField("bit_rate") ?: 0L
        check(
            "bitrate healthy",
            bitRate > 300_000L && bitRate < 40_000_000L,
            String.format(Locale.ROOT, "%.2f Mb/s", bitRate / 1_000_000.0),
        )

        val audioCodec = audio.stringField("codec_name")
        val sampleRate = audio.stringField("sample_rate")
        check(
            "audio aac 48k",
            audioCodec == "aac" && sampleRate == "48000",
            "$audioCodec $sampleRate",
        )

        val audioDuration = audio.doubleField("duration") ?: 0.0
        check(
            "audio duration",
            abs(audioDuration - narrationDuration) < 0.2,
            audio.stringField("duration"),
        )

        val decode = commandRunner.run(
            listOf(ffmpeg.toString(), "-v", "error", "-i", mp4.toString(), "-f", "null", "-"),
        )
        check(
            "full decode without errors",
            decode.exitCode == 0 && decode.stderr.isBlank(),
            decode.stderr.trim().take(120).ifEmpty { "0 errors" },
        )

        val volume = commandRunner.run(
            listOf(
                ffmpeg.toString(),
                "-i", mp4.toString(),
                "-map", "0:a",
                "-af", "volumedetect",
                "-f", "null", "-",
            ),
        )
        val meanDb = parseMeanVolume(volume.stderr)
        check(
            "audio with energy",
            meanDb != null && meanDb > -60.0,
            meanDb?.let { String.format(Locale.ROOT, "%.1f dB", it) } ?: "n/a",
        )

        return RenderQaReport(
            slug = slug,
            frames = expectedFrames,
            durationS = videoDuration,
            fps = expectedFps,
            resolution = "${width}x$height",
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            sha256 = sha256Hex(Files.readAllBytes(mp4)),
            gate = items.all { it.ok },
            items = items,
        )
    }

    private fun parseMeanVolume(stderr: String): Double? {
        for (line in stderr.lineSequence()) {
            val marker = "mean_volume:"
            val index = line.indexOf(marker)
            if (index >= 0) {
                return line.substring(index + marker.length)
                    .replace("dB", "")
                    .trim()
                    .toDoubleOrNull()
            }
        }
        return null
    }

    private fun JsonObject?.stringField(name: String): String =
        ((this?.get(name)) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject?.intField(name: String): Int? =
        ((this?.get(name)) as? JsonPrimitive)?.intOrNull

    private fun JsonObject?.longField(name: String): Long? =
        ((this?.get(name)) as? JsonPrimitive)?.longOrNull

    private fun JsonObject?.doubleField(name: String): Double? =
        ((this?.get(name)) as? JsonPrimitive)?.doubleOrNull

    private companion object {
        fun locateDefaultBinary(name: String, envVar: String): Path? = BinaryLocator.locate(
            name,
            configuredPath = System.getenv(envVar)
                ?.takeIf { it.isNotBlank() }
                ?.let { Path.of(it) },
        )
    }
}
