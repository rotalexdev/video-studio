package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.audio.CommandOutcome
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class StrictRenderPhase4Test {
    @TempDir
    lateinit var temp: Path

    private inner class ScriptedRunner(
        var delayMs: Long = 0,
    ) : CommandRunner {
        val commands = Collections.synchronizedList(mutableListOf<List<String>>())

        override fun run(command: List<String>): CommandOutcome {
            commands += command
            return when {
                command.any { it.contains("ffprobe") } -> {
                    CommandOutcome(exitCode = 0, stdout = probeJson(), stderr = "")
                }

                command.any { it.contains("volumedetect") } -> {
                    CommandOutcome(exitCode = 0, stdout = "", stderr = "mean_volume: -24.1 dB")
                }

                command.any { it == "-framerate" } -> {
                    Files.write(Path.of(command.last()), "fake-mp4".encodeToByteArray())
                    CommandOutcome(exitCode = 0, stdout = "", stderr = "")
                }

                command[1] == "render" -> renderChunk(command)
                else -> CommandOutcome(exitCode = 0, stdout = "", stderr = "")
            }
        }

        fun renderOutputDirs(): List<String> =
            commands
                .filter { it.getOrNull(1) == "render" }
                .map { Path.of(it[it.indexOf("-o") + 1]).fileName.toString() }

        private fun renderChunk(command: List<String>): CommandOutcome {
            if (delayMs > 0) Thread.sleep(delayMs)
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
            val seed = sha256Hex(framesText.encodeToByteArray()).encodeToByteArray()
            repeat(count) { index ->
                Files.write(
                    outDir.resolve("frame-%03d.png".format(index)),
                    pngBytes(1080, 1920, seed + index.toByte()),
                )
            }
            return CommandOutcome(exitCode = 0, stdout = "{}", stderr = "")
        }
    }

    private fun pngBytes(
        width: Int,
        height: Int,
        payload: ByteArray,
    ): ByteArray {
        val buffer = ByteBuffer.allocate(33 + payload.size).order(ByteOrder.BIG_ENDIAN)
        buffer.put(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))
        buffer.putInt(13)
        buffer.put("IHDR".encodeToByteArray())
        buffer.putInt(width)
        buffer.putInt(height)
        buffer.put(byteArrayOf(8, 2, 0, 0, 0))
        buffer.putInt(0)
        buffer.put(payload)
        return buffer.array()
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
            topic = "Scheduler",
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
        stub: ScriptedRunner,
        seams: RenderSeams = RenderSeams(cardSourcesHash = { "cards-v1" }, fontDirs = listOf(temp.resolve("fonts"))),
    ): RenderVideoService =
        RenderVideoService(
            fastCompose =
                FastComposeRunner(
                    workspaceRoot = temp,
                    envFastComposeBin = "/fake/fast-compose",
                    pathEntries = emptyList(),
                    runner = stub,
                ),
            encoder = FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = stub),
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
        chunkSize: Int = 60,
    ): RenderVideoRequest =
        RenderVideoRequest(
            script = script(),
            slug = "scheduler-test",
            narrationWav = narration,
            packageDir = packageDir,
            chunkSize = chunkSize,
            density = 4,
            size = "270x480",
            resume = false,
        )

    @Test
    fun `parallel render produces the sequential hashes`() {
        val narration = narration()
        val sequentialStub = ScriptedRunner()
        val sequential =
            service(sequentialStub)
                .renderVideo(request(narration, temp.resolve("pkg-seq")))

        val parallelStub = ScriptedRunner()
        val parallelSeams =
            RenderSeams(
                cardSourcesHash = { "cards-v1" },
                fontDirs = listOf(temp.resolve("fonts")),
                maxParallelChunks = { 3 },
                inFlightBudgetBytes = { Long.MAX_VALUE / 4 },
            )
        val parallel =
            service(parallelStub, parallelSeams)
                .renderVideo(request(narration, temp.resolve("pkg-par")))

        assertEquals(
            sequential.assembled.map { it.sha256 },
            parallel.assembled.map { it.sha256 },
            "parallel chunking must not change a single assembled frame hash",
        )
        assertEquals(4, parallelStub.renderOutputDirs().size)
        assertTrue(parallel.qa.gate, "${parallel.qa.items}")
    }

    @Test
    fun `expensive chunks split adaptively under parallelism`() {
        val narration = narration()
        val stub = ScriptedRunner(delayMs = 30)
        val seams =
            RenderSeams(
                cardSourcesHash = { "cards-v1" },
                fontDirs = listOf(temp.resolve("fonts")),
                maxParallelChunks = { 2 },
                inFlightBudgetBytes = { Long.MAX_VALUE / 4 },
                splitThresholdMs = { 0L },
                minSplitFrames = { 30 },
            )
        val outcome =
            service(stub, seams).renderVideo(request(narration, temp.resolve("pkg-split"), chunkSize = 60))

        assertEquals(240, outcome.assembled.size)
        val dirs = stub.renderOutputDirs()
        assertTrue(dirs.any { it.endsWith("a") || it.endsWith("b") }, "expected split subdirs in $dirs")
        assertTrue(outcome.qa.gate, "${outcome.qa.items}")
    }

    @Test
    fun `cancellation seam aborts before any render starts`() {
        val narration = narration()
        val stub = ScriptedRunner()
        val seams =
            RenderSeams(
                cardSourcesHash = { "cards-v1" },
                fontDirs = listOf(temp.resolve("fonts")),
                maxParallelChunks = { 2 },
                cancellationRequested = { true },
            )

        assertFailsWith<CancellationException> {
            service(stub, seams).renderVideo(request(narration, temp.resolve("pkg-cancel")))
        }
        assertEquals(0, stub.renderOutputDirs().size)
    }

    @Test
    fun `requestCancel aborts the sequential path between chunks`() {
        val narration = narration()
        val stub = ScriptedRunner()
        val flag = AtomicBoolean(false)
        val seams =
            RenderSeams(
                cardSourcesHash = { "cards-v1" },
                fontDirs = listOf(temp.resolve("fonts")),
                cancellationRequested = { flag.get() },
            )
        val svc = service(stub, seams)
        flag.set(true)

        assertFailsWith<CancellationException> {
            svc.renderVideo(request(narration, temp.resolve("pkg-cancel-seq")))
        }
        assertEquals(0, stub.renderOutputDirs().size)
    }
}
