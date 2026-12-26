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
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StrictRenderPhase3Test {
    @TempDir
    lateinit var temp: Path

    /**
     * Fake fast-compose whose PNG bytes derive from the cue lines
     * the real renderer would consult (active cue plus adjacent
     * prev/next), so a stale cache copy shows up as a different
     * assembled hash than a clean render.
     */
    private inner class ScriptedRunner(
        var pngWidth: Int = 1080,
        var pngHeight: Int = 1920,
    ) : CommandRunner {
        val commands = mutableListOf<List<String>>()

        override fun run(command: List<String>): CommandOutcome {
            commands += command
            return when {
                command.any { it.contains("ffprobe") } -> {
                    CommandOutcome(exitCode = 0, stdout = probeJson(pngWidth, pngHeight), stderr = "")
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
            val outDir = Path.of(command[command.indexOf("-o") + 1])
            Files.createDirectories(outDir)
            val framesText = Files.readString(Path.of(command[2]))
            val indices = parseIndices(framesText)
            val cueLines = framesText.lineSequence().filter { it.contains("SceneCue(") }.toList()
            indices.forEachIndexed { position, frameIndex ->
                val active = cueLines.indexOfFirst { frameIndex in boundsOf(it) }
                val context =
                    listOf(
                        cueLines.getOrNull(active - 1).orEmpty(),
                        cueLines[active],
                        cueLines.getOrNull(active + 1).orEmpty(),
                    ).joinToString("|")
                val payload = sha256Hex("$context@$frameIndex".encodeToByteArray()).encodeToByteArray()
                Files.write(
                    outDir.resolve("frame-%03d.png".format(position)),
                    pngBytes(pngWidth, pngHeight, payload),
                )
            }
            return CommandOutcome(exitCode = 0, stdout = "{}", stderr = "")
        }

        private fun parseIndices(framesText: String): List<Int> {
            val sequence =
                Regex("sequenceOf\\(([0-9, ]*)\\)")
                    .find(framesText)
                    ?.groupValues
                    ?.get(1)
                    .orEmpty()
            return if (sequence.isBlank()) emptyList() else sequence.split(",").map { it.trim().toInt() }
        }

        private fun boundsOf(cueLine: String): IntRange {
            val match = Regex("startFrame = (\\d+), endFrame = (\\d+)").find(cueLine)
            val start = match?.groupValues?.get(1)?.toInt() ?: 0
            val end = match?.groupValues?.get(2)?.toInt() ?: Int.MAX_VALUE
            return start..end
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

    private fun probeJson(
        width: Int,
        height: Int,
    ): String {
        val formatted = String.format(Locale.ROOT, "%.6f", 8.0)
        return """
            {"streams":[
              {"codec_type":"video","codec_name":"h264","width":$width,"height":$height,
               "r_frame_rate":"30/1","nb_frames":"240","duration":"$formatted","pix_fmt":"yuv420p"},
              {"codec_type":"audio","codec_name":"aac","sample_rate":"48000","duration":"$formatted"}
            ],"format":{"bit_rate":"1450000","duration":"$formatted"}}
            """.trimIndent()
    }

    private fun script(edited: Boolean = false): Script =
        Script(
            style = "concept-drop",
            account = "riqueza_mental",
            duration = 8.0,
            voiceWpm = 155,
            topic = "Cache intervals",
            beats =
                (0 until 4).map { index ->
                    Beat(
                        id = "beat-$index",
                        role = "Definición",
                        tIn = index * 2.0,
                        tOut = index * 2.0 + 2.0,
                        onScreen = "narrative/definition-card",
                        onText = if (edited && index == 2) "EDITED" else "TEXT $index",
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
        cacheDir: Path?,
        binaryFile: Path,
    ): RenderVideoService =
        RenderVideoService(
            fastCompose =
                FastComposeRunner(
                    workspaceRoot = temp,
                    envFastComposeBin = binaryFile.toString(),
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
                    cardSourcesHash = { "cards-v1" },
                    fontDirs = listOf(temp.resolve("fonts")),
                    contentCacheDir = { cacheDir },
                ),
        )

    private fun request(
        narration: Path,
        packageDir: Path,
        script: Script = script(),
        density: Int = 4,
        size: String = "270x480",
    ): RenderVideoRequest =
        RenderVideoRequest(
            script = script,
            slug = "cache-test",
            narrationWav = narration,
            packageDir = packageDir,
            chunkSize = 60,
            density = density,
            size = size,
            resume = false,
        )

    private fun fakeBinary(): Path {
        val bin = temp.resolve("fake-fast-compose")
        Files.writeString(bin, "binary-v1")
        return bin
    }

    @Test
    fun `second package hits the shared cache without rendering`() {
        val narration = narration()
        val bin = fakeBinary()
        val stub = ScriptedRunner()
        val cacheDir = temp.resolve("cas")
        val svc = service(stub, cacheDir, bin)

        val first = svc.renderVideo(request(narration, temp.resolve("pkg1")))
        stub.commands.clear()
        val second = svc.renderVideo(request(narration, temp.resolve("pkg2")))

        assertEquals(0, stub.renderOutputDirs().size, "CAS hit must not invoke fast-compose")
        assertEquals(
            first.assembled.map { it.sha256 },
            second.assembled.map { it.sha256 },
        )
        assertTrue(
            second.qa.instrumentation
                ?.chunks
                ?.all { it.cacheHit } == true,
        )
    }

    @Test
    fun `editing one beat re-renders only affected chunks and matches clean render`() {
        val narration = narration()
        val bin = fakeBinary()
        val stub = ScriptedRunner()
        val cacheDir = temp.resolve("cas")
        val svc = service(stub, cacheDir, bin)

        svc.renderVideo(request(narration, temp.resolve("base")))
        stub.commands.clear()
        val editedOutcome =
            svc.renderVideo(request(narration, temp.resolve("edited"), script = script(edited = true)))

        val renderedDirs = stub.renderOutputDirs().toSet()
        assertEquals(
            setOf("chunk-001", "chunk-002", "chunk-003"),
            renderedDirs,
            "only the edited chunk and its cue neighbours may re-render",
        )

        stub.commands.clear()
        val cleanOutcome =
            service(stub, null, bin)
                .renderVideo(request(narration, temp.resolve("clean"), script = script(edited = true)))
        assertEquals(
            cleanOutcome.assembled.map { it.sha256 },
            editedOutcome.assembled.map { it.sha256 },
            "final hash after edit must equal the clean render hash",
        )
    }

    @Test
    fun `density change invalidates the cache`() {
        val narration = narration()
        val bin = fakeBinary()
        val stub = ScriptedRunner()
        val svc = service(stub, temp.resolve("cas"), bin)
        svc.renderVideo(request(narration, temp.resolve("pkg-hi")))
        stub.commands.clear()

        stub.pngWidth = 720
        stub.pngHeight = 1281
        svc.renderVideo(
            request(narration, temp.resolve("pkg-lo"), density = 3, size = "240x427"),
        )

        assertEquals(4, stub.renderOutputDirs().size, "density change must re-render every chunk")
    }

    @Test
    fun `binary change invalidates the cache`() {
        val narration = narration()
        val bin = fakeBinary()
        val stub = ScriptedRunner()
        val svc = service(stub, temp.resolve("cas"), bin)
        svc.renderVideo(request(narration, temp.resolve("pkg1")))
        stub.commands.clear()

        Files.writeString(bin, "binary-v2-changed")
        svc.renderVideo(request(narration, temp.resolve("pkg2")))

        assertEquals(4, stub.renderOutputDirs().size, "binary change must re-render every chunk")
    }

    @Test
    fun `deleted cache still renders correctly`() {
        val narration = narration()
        val bin = fakeBinary()
        val stub = ScriptedRunner()
        val cacheDir = temp.resolve("cas")
        val svc = service(stub, cacheDir, bin)
        val first = svc.renderVideo(request(narration, temp.resolve("pkg1")))

        Files.walk(cacheDir).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
        stub.commands.clear()
        val second = svc.renderVideo(request(narration, temp.resolve("pkg2")))

        assertEquals(4, stub.renderOutputDirs().size)
        assertEquals(first.assembled.map { it.sha256 }, second.assembled.map { it.sha256 })
    }
}
