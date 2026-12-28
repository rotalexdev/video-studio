package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.audio.CommandOutcome
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StrictRenderPhase5Test {
    @TempDir
    lateinit var temp: Path

    private inner class StubRunner : CommandRunner {
        val commands = Collections.synchronizedList(mutableListOf<List<String>>())
        var segmentEncodes: Int = 0
        var concats: Int = 0

        override fun run(command: List<String>): CommandOutcome {
            commands += command
            return when {
                command.any { it.contains("ffprobe") } -> {
                    CommandOutcome(exitCode = 0, stdout = probeJson(), stderr = "")
                }

                command.any { it.contains("volumedetect") } -> {
                    CommandOutcome(exitCode = 0, stdout = "", stderr = "mean_volume: -24.1 dB")
                }

                command.contains("concat") -> {
                    concats++
                    Files.write(Path.of(command.last()), "fake-mp4".encodeToByteArray())
                    CommandOutcome(exitCode = 0, stdout = "", stderr = "")
                }

                command.any { it.contains("frame-%03d.png") } -> {
                    segmentEncodes++
                    Files.write(Path.of(command.last()), "segment".encodeToByteArray())
                    CommandOutcome(exitCode = 0, stdout = "", stderr = "")
                }

                command[1] == "render" -> renderChunk(command)
                else -> CommandOutcome(exitCode = 0, stdout = "", stderr = "")
            }
        }

        private fun renderChunk(command: List<String>): CommandOutcome {
            val outDir = Path.of(command[command.indexOf("-o") + 1])
            Files.createDirectories(outDir)
            val framesText = Files.readString(Path.of(command[2]))
            val sequence =
                Regex("sequenceOf\\(([0-9, ]*)\\)")
                    .find(framesText)
                    ?.groupValues
                    ?.get(1)
                    .orEmpty()
            val count = if (sequence.isBlank()) 0 else sequence.split(",").size
            // Real decodable PNGs: the streaming encoder ImageIO-decodes every frame.
            val image = java.awt.image.BufferedImage(1080, 1920, java.awt.image.BufferedImage.TYPE_INT_RGB)
            repeat(count) { index ->
                javax.imageio.ImageIO.write(
                    image,
                    "png",
                    outDir.resolve("frame-%03d.png".format(index)).toFile(),
                )
            }
            return CommandOutcome(exitCode = 0, stdout = "{}", stderr = "")
        }
    }

    private class FakeStreamProcess(
        val stdin: ByteArrayOutputStream,
        val output: Path,
    ) : Process() {
        override fun getOutputStream(): OutputStream = stdin

        override fun getErrorStream() = ByteArrayInputStream(byteArrayOf())

        override fun getInputStream() = ByteArrayInputStream(byteArrayOf())

        override fun waitFor(): Int {
            Files.write(output, "streamed-mp4".encodeToByteArray())
            return 0
        }

        override fun waitFor(
            timeout: Long,
            unit: TimeUnit,
        ): Boolean {
            forceWait()
            return true
        }

        private fun forceWait() {
            Files.write(output, "streamed-mp4".encodeToByteArray())
        }

        override fun exitValue(): Int = 0

        override fun destroy() = Unit

        override fun destroyForcibly(): Process = this

        override fun isAlive(): Boolean = false
    }

    private fun probeJson(): String {
        val formatted = String.format(Locale.ROOT, "%.6f", 8.0)
        return """
            {"streams":[
              {"codec_type":"video","codec_name":"h264","width":1080,"height":1920,
               "r_frame_rate":"30/1","nb_frames":"240","duration":"$formatted","pix_fmt":"yuv420p"},
              {"codec_type":"audio","codec_name":"aac","sample_rate":"48000","duration":"$formatted"}
            ],"format":{"bit_rate":"1450000","duration":"$formatted"}}
            """.trimIndent()
    }

    private fun script(): Script =
        Script(
            style = "concept-drop",
            account = "riqueza_mental",
            duration = 8.0,
            voiceWpm = 155,
            topic = "Encode paths",
            beats =
                (0 until 4).map { index ->
                    Beat(
                        id = "beat-$index",
                        role = "Definición",
                        tIn = index * 2.0,
                        tOut = index * 2.0 + 2.0,
                        onScreen = "narrative/definition-card",
                        onText = "TEXT $index",
                        voice = "voice $index",
                    )
                },
        )

    private fun narration(): Path {
        val path = temp.resolve("narration.wav")
        BenchFixtures.writeExactWav(path, 8.0)
        return path
    }

    private fun service(
        stub: StubRunner,
        seams: RenderSeams,
        encoder: FfmpegEncoder =
            FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = stub),
    ): RenderVideoService =
        RenderVideoService(
            fastCompose =
                FastComposeRunner(
                    workspaceRoot = temp,
                    envFastComposeBin = "/fake/fast-compose",
                    pathEntries = emptyList(),
                    runner = stub,
                ),
            encoder = encoder,
            qa =
                RenderQa(
                    ffprobeBinary = Path.of("/fake/ffprobe"),
                    ffmpegBinary = Path.of("/fake/ffmpeg"),
                    runner = stub,
                ),
            seams = seams,
        )

    private fun request(
        narration: Path,
        packageDir: Path,
    ): RenderVideoRequest =
        RenderVideoRequest(
            script = script(),
            slug = "encode-test",
            narrationWav = narration,
            packageDir = packageDir,
            chunkSize = 120,
            density = 4,
            size = "270x480",
            resume = false,
        )

    @Test
    fun `streaming path encodes through the pipe and passes qa`() {
        val narration = narration()
        val stub = StubRunner()
        val stdin = ByteArrayOutputStream()
        var captured: List<String> = emptyList()
        val encoder =
            FfmpegEncoder(
                binary = Path.of("/fake/ffmpeg"),
                runner = stub,
                streamProcessFactory = { command ->
                    captured = command
                    FakeStreamProcess(stdin, Path.of(command.last()))
                },
            )
        val seams =
            RenderSeams(
                cardSourcesHash = { "cards-v1" },
                encodePath = { EncodePath.STREAM_RGBA },
            )

        val outcome =
            service(stub, seams, encoder).renderVideo(request(narration, temp.resolve("pkg-stream")))

        assertTrue(outcome.qa.gate, "${outcome.qa.items}")
        assertTrue(captured.contains("pipe:0"), "$captured")
        assertTrue(stdin.size() > 0, "writer must pipe raw frames")
        assertTrue(Files.isRegularFile(temp.resolve("pkg-stream").resolve("render.mp4")))
    }

    @Test
    fun `segments path caches encoded segments across packages`() {
        val narration = narration()
        val stub = StubRunner()
        val seams =
            RenderSeams(
                cardSourcesHash = { "cards-v1" },
                encodePath = { EncodePath.SEGMENTS },
                contentCacheDir = { temp.resolve("cas") },
            )
        val svc = service(stub, seams)

        val first = svc.renderVideo(request(narration, temp.resolve("pkg-seg1")))
        assertTrue(first.qa.gate, "${first.qa.items}")
        assertEquals(2, stub.segmentEncodes, "two 120-frame chunks encode two segments")
        assertEquals(1, stub.concats)

        val second = svc.renderVideo(request(narration, temp.resolve("pkg-seg2")))
        assertTrue(second.qa.gate, "${second.qa.items}")
        assertEquals(2, stub.segmentEncodes, "second package must hit cached segments")
        assertEquals(2, stub.concats)
    }
}
