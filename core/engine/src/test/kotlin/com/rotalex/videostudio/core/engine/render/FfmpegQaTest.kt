package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.engine.audio.CommandOutcome
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import com.rotalex.videostudio.core.engine.audio.MockProvider
import com.rotalex.videostudio.core.engine.audio.VoiceProfileLoader
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class FfmpegEncoderTest {
    @TempDir
    lateinit var temp: Path

    private class StubRunnerProbe(
        var exitCode: Int = 0,
        var stderr: String = "",
        var writeOutput: Boolean = true,
    ) {
        val commands = mutableListOf<List<String>>()

        val runner: CommandRunner = mockk<CommandRunner>().also { mock ->
            every { mock.run(any()) } answers {
                val command = firstArg<List<String>>()
                this@StubRunnerProbe.commands += command
                if (this@StubRunnerProbe.exitCode == 0 && this@StubRunnerProbe.writeOutput) {
                    Files.write(Path.of(command.last()), "fake-mp4".encodeToByteArray())
                }
                CommandOutcome(
                    exitCode = this@StubRunnerProbe.exitCode,
                    stdout = "",
                    stderr = this@StubRunnerProbe.stderr,
                )
            }
        }
    }

    private fun narration(): Path {
        val path = temp.resolve("narration.wav")
        Files.write(path, byteArrayOf(1, 2, 3))
        return path
    }

    private fun framesDir(): Path = Files.createDirectories(temp.resolve("frames"))

    @Test
    fun `encode builds the plan argv and verifies the output`() {
        val stub = StubRunnerProbe()
        val encoder = FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = stub.runner)
        val frames = framesDir()
        val narrationWav = narration()
        val output = temp.resolve("render.mp4")

        val result = encoder.encode(frames, narrationWav, output)

        assertEquals(
            listOf(
                Path.of("/fake/ffmpeg").toString(),
                "-y",
                "-framerate", "30",
                "-i", frames.resolve("%05d.png").toString(),
                "-i", narrationWav.toString(),
                "-c:v", "libx264",
                "-preset", "medium",
                "-crf", "18",
                "-pix_fmt", "yuv420p",
                "-g", "60",
                "-c:a", "aac",
                "-b:a", "192k",
                "-ar", "48000",
                "-shortest",
                "-movflags", "+faststart",
                output.toString(),
            ),
            result.command,
        )
        assertTrue(result.executed)
        assertEquals(output.toString(), result.output)
        assertTrue(Files.isRegularFile(output))
    }

    @Test
    fun `dry run returns the command without executing`() {
        val stub = StubRunnerProbe()
        val encoder = FfmpegEncoder(binary = null, runner = stub.runner)

        val result = encoder.encode(
            framesDir(),
            narration(),
            temp.resolve("render.mp4"),
            dryRun = true,
        )

        assertFalse(result.executed)
        assertEquals("ffmpeg", result.command.first())
        assertTrue(stub.commands.isEmpty())
    }

    @Test
    fun `non-zero exit surfaces stderr`() {
        val stub = StubRunnerProbe(exitCode = 2, stderr = "boom encode")
        val encoder = FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = stub.runner)

        val error = assertFailsWith<IllegalStateException> {
            encoder.encode(framesDir(), narration(), temp.resolve("render.mp4"))
        }

        assertTrue(error.message!!.contains("boom encode"), error.message)
    }

    @Test
    fun `success without output file fails`() {
        val stub = StubRunnerProbe(writeOutput = false)
        val encoder = FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = stub.runner)

        val error = assertFailsWith<IllegalStateException> {
            encoder.encode(framesDir(), narration(), temp.resolve("render.mp4"))
        }

        assertTrue(error.message!!.contains("missing"), error.message)
    }

    @Test
    fun `missing narration is rejected before running`() {
        val stub = StubRunnerProbe()
        val encoder = FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = stub.runner)

        assertFailsWith<IllegalArgumentException> {
            encoder.encode(framesDir(), temp.resolve("nope.wav"), temp.resolve("render.mp4"))
        }
        assertTrue(stub.commands.isEmpty())
    }
}

class RenderQaTest {
    @TempDir
    lateinit var temp: Path

    private class StubRunnerProbe(
        var probeStdout: String = "{}",
        var probeExit: Int = 0,
        var decodeExit: Int = 0,
        var decodeStderr: String = "",
        var volumeStderr: String = "mean_volume: -24.1 dB",
    ) {
        val commands = mutableListOf<List<String>>()

        val runner: CommandRunner = mockk<CommandRunner>().also { mock ->
            every { mock.run(any()) } answers {
                val probe = this@StubRunnerProbe
                val command = firstArg<List<String>>()
                probe.commands += command
                when {
                    command.any { it.contains("ffprobe") } ->
                        CommandOutcome(exitCode = probe.probeExit, stdout = probe.probeStdout, stderr = "")
                    command.any { it.contains("volumedetect") } ->
                        CommandOutcome(exitCode = 0, stdout = "", stderr = probe.volumeStderr)
                    else -> CommandOutcome(exitCode = probe.decodeExit, stdout = "", stderr = probe.decodeStderr)
                }
            }
        }
    }

    private fun narrationWav(): Pair<Path, Double> {
        val voice = VoiceProfileLoader().loadBundled().first()
        val bytes = runBlocking {
            MockProvider(listOf(voice)).synthesize(
                TtsRequest(text = "uno dos tres cuatro cinco seis", voice = voice),
            ).audio
        }
        val path = temp.resolve("narration.wav")
        Files.write(path, bytes)
        val duration = com.rotalex.videostudio.core.engine.audio.WavAnalyzer()
            .analyzeBytes(bytes).durationS
        return path to duration
    }

    private fun probeJson(
        duration: Double,
        nbFrames: String = "1030",
        bitRate: String = "1450000",
    ): String {
        val formatted = String.format(Locale.ROOT, "%.6f", duration)
        return """
            {"streams":[
              {"codec_type":"video","codec_name":"h264","width":1080,"height":1920,
               "r_frame_rate":"30/1","nb_frames":"$nbFrames","duration":"$formatted","pix_fmt":"yuv420p"},
              {"codec_type":"audio","codec_name":"aac","sample_rate":"48000","duration":"$formatted"}
            ],"format":{"bit_rate":"$bitRate","duration":"$formatted"}}
        """.trimIndent()
    }

    private fun mp4(): Path {
        val path = temp.resolve("render.mp4")
        Files.write(path, "fake-mp4-bytes".encodeToByteArray())
        return path
    }

    @Test
    fun `happy path passes all ten checks`() {
        val (narration, duration) = narrationWav()
        val stub = StubRunnerProbe(probeStdout = probeJson(duration))
        val qa = RenderQa(
            ffprobeBinary = Path.of("/fake/ffprobe"),
            ffmpegBinary = Path.of("/fake/ffmpeg"),
            runner = stub.runner,
        )

        val report = qa.verify(
            mp4 = mp4(),
            narrationWav = narration,
            expectedFrames = 1030,
            slug = "stat-rush-feroz",
        )

        assertTrue(report.gate)
        assertEquals(10, report.items.size)
        assertTrue(report.items.all { it.ok }, "${report.items}")
        assertEquals(
            listOf(
                "video codec h264",
                "fps exact",
                "nb_frames",
                "duration",
                "resolution",
                "bitrate healthy",
                "audio aac 48k",
                "audio duration",
                "full decode without errors",
                "audio with energy",
            ),
            report.items.map { it.name },
        )
        assertEquals("stat-rush-feroz", report.slug)
        assertEquals(1030, report.frames)
        assertEquals(duration, report.durationS, 0.000001)
        assertEquals(30, report.fps)
        assertEquals("1080x1920", report.resolution)
        assertEquals("h264", report.videoCodec)
        assertEquals("aac", report.audioCodec)
        assertEquals(sha256Hex("fake-mp4-bytes".encodeToByteArray()), report.sha256)
    }

    @Test
    fun `frame count mismatch fails the gate without throwing`() {
        val (narration, duration) = narrationWav()
        val stub = StubRunnerProbe(probeStdout = probeJson(duration, nbFrames = "999"))
        val qa = RenderQa(
            ffprobeBinary = Path.of("/fake/ffprobe"),
            ffmpegBinary = Path.of("/fake/ffmpeg"),
            runner = stub.runner,
        )

        val report = qa.verify(
            mp4 = mp4(),
            narrationWav = narration,
            expectedFrames = 1030,
            slug = "s",
        )

        assertFalse(report.gate)
        val item = report.items.single { it.name == "nb_frames" }
        assertFalse(item.ok)
        assertEquals("999", item.detail)
    }

    @Test
    fun `low audio energy fails its check`() {
        val (narration, duration) = narrationWav()
        val stub = StubRunnerProbe(
            probeStdout = probeJson(duration),
            volumeStderr = "mean_volume: -70.0 dB",
        )
        val qa = RenderQa(
            ffprobeBinary = Path.of("/fake/ffprobe"),
            ffmpegBinary = Path.of("/fake/ffmpeg"),
            runner = stub.runner,
        )

        val report = qa.verify(
            mp4 = mp4(),
            narrationWav = narration,
            expectedFrames = 1030,
            slug = "s",
        )

        assertFalse(report.gate)
        assertFalse(report.items.single { it.name == "audio with energy" }.ok)
    }

    @Test
    fun `unreadable probe output fails`() {
        val (narration, _) = narrationWav()
        val stub = StubRunnerProbe(probeStdout = "not json")
        val qa = RenderQa(
            ffprobeBinary = Path.of("/fake/ffprobe"),
            ffmpegBinary = Path.of("/fake/ffmpeg"),
            runner = stub.runner,
        )

        val error = assertFailsWith<IllegalStateException> {
            qa.verify(mp4 = mp4(), narrationWav = narration, expectedFrames = 1, slug = "s")
        }

        assertTrue(error.message!!.contains("JSON"), error.message)
    }

    @Test
    fun `missing ffprobe fails before running anything`() {
        val (narration, _) = narrationWav()
        val stub = StubRunnerProbe()
        val qa = RenderQa(
            ffprobeBinary = null,
            ffmpegBinary = Path.of("/fake/ffmpeg"),
            runner = stub.runner,
        )

        val error = assertFailsWith<IllegalStateException> {
            qa.verify(mp4 = mp4(), narrationWav = narration, expectedFrames = 1, slug = "s")
        }

        assertTrue(error.message!!.contains("not found"), error.message)
        assertTrue(stub.commands.isEmpty())
    }
}
