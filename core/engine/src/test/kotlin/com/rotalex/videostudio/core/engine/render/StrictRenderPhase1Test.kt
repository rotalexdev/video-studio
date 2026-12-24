package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.audio.CommandOutcome
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StrictRenderPhase1Test {
    @TempDir
    lateinit var temp: Path

    private inner class ScriptedRunner(
        var pngCount: Int = 120,
        var probeJson: String = "{}",
        var pngWidth: Int = 1080,
        var pngHeight: Int = 1920,
    ) : CommandRunner {
        val commands = mutableListOf<List<String>>()

        override fun run(command: List<String>): CommandOutcome {
            commands += command
            return when {
                command.any { it.contains("ffprobe") } -> {
                    CommandOutcome(exitCode = 0, stdout = probeJson, stderr = "")
                }

                command.any { it.contains("volumedetect") } -> {
                    CommandOutcome(exitCode = 0, stdout = "", stderr = "mean_volume: -24.1 dB")
                }

                command.any { it == "-framerate" } -> {
                    Files.write(Path.of(command.last()), "fake-mp4".encodeToByteArray())
                    CommandOutcome(exitCode = 0, stdout = "", stderr = "")
                }

                command[1] == "render" -> {
                    val outDir = Path.of(command[command.indexOf("-o") + 1])
                    Files.createDirectories(outDir)
                    repeat(pngCount) { index ->
                        Files.write(
                            outDir.resolve("frame-%03d.png".format(index)),
                            pngBytes(pngWidth, pngHeight),
                        )
                    }
                    CommandOutcome(exitCode = 0, stdout = "{}", stderr = "")
                }

                else -> CommandOutcome(exitCode = 0, stdout = "", stderr = "")
            }
        }

        fun renderInvocations(): Int = commands.count { it.getOrNull(1) == "render" }
    }

    private fun pngBytes(
        width: Int,
        height: Int,
    ): ByteArray {
        val buffer = ByteBuffer.allocate(33).order(ByteOrder.BIG_ENDIAN)
        buffer.put(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))
        buffer.putInt(13)
        buffer.put("IHDR".encodeToByteArray())
        buffer.putInt(width)
        buffer.putInt(height)
        buffer.put(byteArrayOf(8, 2, 0, 0, 0))
        buffer.putInt(0)
        return buffer.array()
    }

    private fun script(): Script =
        Script(
            style = "concept-drop",
            account = "riqueza_mental",
            duration = 4.0,
            voiceWpm = 155,
            topic = "Atención",
            beats =
                listOf(
                    Beat(
                        id = "definicion",
                        role = "Definición",
                        tIn = 0.0,
                        tOut = 2.5,
                        onScreen = "narrative/definition-card",
                        onText = "EL 92",
                        voice = "El noventa y dos por ciento abandona antes temprano",
                    ),
                    Beat(
                        id = "porque",
                        role = "Por qué",
                        tIn = 2.5,
                        tOut = 4.0,
                        onScreen = "text/keyword-pop",
                        onText = "NO ES CAPACIDAD",
                        voice = "Solo tres de diez",
                    ),
                ),
        )

    private fun wav(
        durationS: Double,
        name: String = "narration.wav",
    ): Path {
        val sampleRate = 24_000
        val samples = (durationS * sampleRate).toInt()
        val dataSize = samples * 2
        val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".encodeToByteArray())
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".encodeToByteArray())
        buffer.put("fmt ".encodeToByteArray())
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(1)
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * 2)
        buffer.putShort(2)
        buffer.putShort(16)
        buffer.put("data".encodeToByteArray())
        buffer.putInt(dataSize)
        for (index in 0 until samples) {
            val value = (12_000 * sin(2.0 * PI * 220.0 * index / sampleRate)).toInt()
            buffer.putShort(value.toShort())
        }
        val path = temp.resolve(name)
        Files.write(path, buffer.array())
        return path
    }

    private fun probeJson(
        width: Int,
        height: Int,
    ): String {
        val formatted = String.format(Locale.ROOT, "%.6f", 4.0)
        return """
            {"streams":[
              {"codec_type":"video","codec_name":"h264","width":$width,"height":$height,
               "r_frame_rate":"30/1","nb_frames":"120","duration":"$formatted","pix_fmt":"yuv420p"},
              {"codec_type":"audio","codec_name":"aac","sample_rate":"48000","duration":"$formatted"}
            ],"format":{"bit_rate":"1450000","duration":"$formatted"}}
            """.trimIndent()
    }

    private fun service(
        stub: ScriptedRunner,
        cardHash: () -> String? = { "cards-v1" },
        fonts: List<Path> = listOf(temp.resolve("fonts")),
        pidAlive: (Long) -> Boolean = { pid -> ProcessHandle.of(pid).isPresent },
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
            seams =
                RenderSeams(
                    cardSourcesHash = cardHash,
                    fontDirs = fonts,
                    pidAlive = pidAlive,
                ),
        )

    private fun request(
        narration: Path,
        packageDir: Path,
        density: Int = 4,
        size: String = "270x480",
        resume: Boolean = false,
    ): RenderVideoRequest =
        RenderVideoRequest(
            script = script(),
            slug = "concept-drop-mental",
            narrationWav = narration,
            packageDir = packageDir,
            chunkSize = 120,
            density = density,
            size = size,
            resume = resume,
        )

    @Test
    fun `draft render is not reused by a final resume`() {
        val narration = wav(4.0)
        val packageDir = temp.resolve("pkg")
        val stub = ScriptedRunner(pngWidth = 720, pngHeight = 1281, probeJson = probeJson(720, 1281))
        val svc = service(stub)
        svc.renderVideo(request(narration, packageDir, density = 3, size = "240x427"))
        stub.commands.clear()

        stub.pngWidth = 1080
        stub.pngHeight = 1920
        stub.probeJson = probeJson(1080, 1920)
        val outcome = svc.renderVideo(request(narration, packageDir, resume = true))

        assertEquals(1, stub.renderInvocations(), "final resume must re-render draft chunks")
        assertEquals(120, outcome.assembled.size)
        assertTrue(outcome.qa.gate, "${outcome.qa.items}")
    }

    @Test
    fun `card source change invalidates resume at identical dimensions`() {
        val narration = wav(4.0)
        val packageDir = temp.resolve("pkg")
        val stub = ScriptedRunner(probeJson = probeJson(1080, 1920))
        var cardHash = "cards-v1"
        val svc = service(stub, cardHash = { cardHash })
        svc.renderVideo(request(narration, packageDir))
        stub.commands.clear()

        cardHash = "cards-v2"
        svc.renderVideo(request(narration, packageDir, resume = true))

        assertEquals(1, stub.renderInvocations(), "card change must re-render even at same size")
    }

    @Test
    fun `font change invalidates resume`() {
        val narration = wav(4.0)
        val packageDir = temp.resolve("pkg")
        val fontsDir = temp.resolve("fonts")
        Files.createDirectories(fontsDir)
        Files.write(fontsDir.resolve("dummy.ttf"), byteArrayOf(1, 2, 3))
        val stub = ScriptedRunner(probeJson = probeJson(1080, 1920))
        val svc = service(stub, fonts = listOf(fontsDir))
        svc.renderVideo(request(narration, packageDir))
        stub.commands.clear()

        Files.write(fontsDir.resolve("dummy.ttf"), byteArrayOf(9, 8, 7, 6))
        svc.renderVideo(request(narration, packageDir, resume = true))

        assertEquals(1, stub.renderInvocations(), "font change must re-render")
    }

    @Test
    fun `truncated or corrupted png with correct count is re-rendered on resume`() {
        val narration = wav(4.0)
        val stub = ScriptedRunner(probeJson = probeJson(1080, 1920))
        val svc = service(stub)

        val truncatedDir = temp.resolve("pkg-truncated")
        svc.renderVideo(request(narration, truncatedDir))
        val truncated =
            truncatedDir.resolve("frames").resolve("chunk-000").resolve("frame-000.png")
        Files.write(truncated, Files.readAllBytes(truncated).copyOf(10))
        stub.commands.clear()
        svc.renderVideo(request(narration, truncatedDir, resume = true))
        assertEquals(1, stub.renderInvocations(), "truncated PNG must be re-rendered")

        val corruptedDir = temp.resolve("pkg-corrupted")
        svc.renderVideo(request(narration, corruptedDir))
        val corrupted =
            corruptedDir.resolve("frames").resolve("chunk-000").resolve("frame-005.png")
        val bytes = Files.readAllBytes(corrupted)
        bytes[30] = (bytes[30].toInt() xor 0xFF).toByte()
        Files.write(corrupted, bytes)
        stub.commands.clear()
        val outcome = svc.renderVideo(request(narration, corruptedDir, resume = true))
        assertEquals(1, stub.renderInvocations(), "corrupted PNG must be re-rendered")
        assertEquals(120, outcome.assembled.size)
    }

    @Test
    fun `stale pngs from a larger previous chunk are cleaned before rendering`() {
        val narration = wav(4.0)
        val packageDir = temp.resolve("pkg")
        val chunkDir = packageDir.resolve("frames").resolve("chunk-000")
        Files.createDirectories(chunkDir)
        repeat(123) { index ->
            Files.write(chunkDir.resolve("stale-%03d.png".format(index)), pngBytes(1080, 1920))
        }
        val stub = ScriptedRunner(probeJson = probeJson(1080, 1920))

        val outcome = service(stub).renderVideo(request(narration, packageDir))

        assertEquals(120, outcome.assembled.size)
        val remaining =
            Files.list(chunkDir).use { stream ->
                stream.filter { it.fileName.toString().endsWith(".png") }.count()
            }
        assertEquals(120L, remaining)
    }

    @Test
    fun `audio duration mismatch fails before rendering and writes nothing`() {
        val narration = wav(2.0)
        val packageDir = temp.resolve("pkg-audio")
        val stub = ScriptedRunner(probeJson = probeJson(1080, 1920))

        val error =
            assertFailsWith<IllegalArgumentException> {
                service(stub).renderVideo(request(narration, packageDir))
            }

        assertTrue(error.message.orEmpty().contains("Narration duration"), error.message)
        assertTrue(stub.commands.isEmpty())
        assertFalse(Files.exists(packageDir))
    }

    @Test
    fun `coverage gap fails before rendering`() {
        val narration = wav(4.0)
        val packageDir = temp.resolve("pkg-coverage")
        val stub = ScriptedRunner(probeJson = probeJson(1080, 1920))
        val gapped =
            script().copy(
                beats =
                    listOf(
                        script().beats[0],
                        script().beats[1].copy(tIn = 3.0),
                    ),
            )

        val error =
            assertFailsWith<IllegalArgumentException> {
                service(stub).renderVideo(request(narration, packageDir).copy(script = gapped))
            }

        assertTrue(error.message.orEmpty().contains("coverage"), error.message)
        assertTrue(stub.commands.isEmpty())
        assertFalse(Files.exists(packageDir))
    }

    @Test
    fun `encoder command never carries shortest`() {
        val stub = ScriptedRunner()
        val frames = Files.createDirectories(temp.resolve("frames"))
        val encoder = FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = stub)

        val result = encoder.encode(frames, wav(4.0), temp.resolve("out.mp4"), dryRun = true)

        assertFalse(result.command.contains("-shortest"), "${result.command}")
    }

    @Test
    fun `crashed lock recovers while a live lock still blocks`() {
        val narration = wav(4.0)
        val now = System.currentTimeMillis()
        val stub = ScriptedRunner(probeJson = probeJson(1080, 1920))

        val deadDir = temp.resolve("pkg-dead-lock")
        Files.createDirectories(deadDir)
        Files.writeString(
            deadDir.resolve("render.lock"),
            "pid=999999937 started=${now - 7_200_000L} slug=s\n",
        )
        val recovered =
            service(stub, pidAlive = { false }).renderVideo(request(narration, deadDir))
        assertFalse(Files.exists(deadDir.resolve("render.lock")))
        assertTrue(
            recovered.warnings.any { it.contains("stale render lock") },
            "${recovered.warnings}",
        )

        val liveDir = temp.resolve("pkg-live-lock")
        Files.createDirectories(liveDir)
        val liveLock = liveDir.resolve("render.lock")
        Files.writeString(liveLock, "pid=424242 started=$now slug=s\n")
        stub.commands.clear()
        assertFailsWith<IllegalStateException> {
            service(stub, pidAlive = { true }).renderVideo(request(narration, liveDir))
        }
        assertTrue(Files.isRegularFile(liveLock))
        assertEquals(0, stub.renderInvocations())

        val agedDir = temp.resolve("pkg-aged-lock")
        Files.createDirectories(agedDir)
        Files.writeString(
            agedDir.resolve("render.lock"),
            "pid=424242 started=${now - 90_000_000L} slug=s\n",
        )
        service(stub, pidAlive = { true }).renderVideo(request(narration, agedDir))
        assertFalse(Files.exists(agedDir.resolve("render.lock")))
    }

    @Test
    fun `instrumentation records stages chunks binaries and resume cache hits`() {
        val narration = wav(4.0)
        val packageDir = temp.resolve("pkg")
        val stub = ScriptedRunner(probeJson = probeJson(1080, 1920))
        val svc = service(stub)
        svc.renderVideo(request(narration, packageDir))

        val report =
            kotlinx.serialization.json.Json
                .parseToJsonElement(Files.readString(packageDir.resolve("render_report.json")))
                .jsonObject
        val instrumentation = report["instrumentation"]?.jsonObject
        assertTrue(instrumentation != null, "report must carry instrumentation: $report")
        assertEquals(1, instrumentation["schemaVersion"]?.jsonPrimitive?.intOrNull)
        val stageNames =
            instrumentation["stages"]?.jsonArray.orEmpty().map {
                it.jsonObject["stage"]
                    ?.jsonPrimitive
                    ?.contentOrNull()
                    .orEmpty()
            }
        assertEquals(listOf("plan", "generate", "fastCompose", "assemble", "ffmpeg", "qa"), stageNames)
        val chunk = instrumentation["chunks"]?.jsonArray?.single()?.jsonObject
        assertEquals(1, chunk?.get("attempts")?.jsonPrimitive?.intOrNull)
        assertEquals(
            false,
            chunk
                ?.get("cacheHit")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.toBoolean(),
        )
        assertTrue((chunk?.get("pngBytes")?.jsonPrimitive?.longOrNull ?: 0L) > 0L)
        val binaryNames =
            instrumentation["binaries"]?.jsonArray.orEmpty().map {
                it.jsonObject["name"]
                    ?.jsonPrimitive
                    ?.contentOrNull()
                    .orEmpty()
            }
        assertEquals(listOf("fast-compose", "ffmpeg"), binaryNames)
        assertEquals(0, instrumentation["cacheHits"]?.jsonPrimitive?.intOrNull)
        assertEquals(1, instrumentation["cacheMisses"]?.jsonPrimitive?.intOrNull)
        assertEquals(4.0, instrumentation["narrationDurationS"]?.jsonPrimitive?.doubleOrNull)
        assertEquals(4.0, instrumentation["plannedDurationS"]?.jsonPrimitive?.doubleOrNull)
        assertEquals(0.0, instrumentation["audioDeltaS"]?.jsonPrimitive?.doubleOrNull)

        stub.commands.clear()
        val resumedOutcome = svc.renderVideo(request(narration, packageDir, resume = true))
        assertEquals(0, stub.renderInvocations(), "valid resume must not re-render")
        val resumedInstrumentation = resumedOutcome.qa.instrumentation
        assertEquals(1, resumedInstrumentation?.cacheHits)
        assertEquals(0, resumedInstrumentation?.cacheMisses)
        assertEquals(true, resumedInstrumentation?.chunks?.single()?.cacheHit)
    }
}
