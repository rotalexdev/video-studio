package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.audio.CommandOutcome
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import com.rotalex.videostudio.core.engine.audio.WavAnalyzer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RenderVideoServiceTest {
    @TempDir
    lateinit var temp: Path

    private inner class ScriptedRunner(
        var pngCount: Int = 120,
        var probeJson: String = "{}",
        var volumeStderr: String = "mean_volume: -24.1 dB",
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
                    CommandOutcome(exitCode = 0, stdout = "", stderr = volumeStderr)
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

                else -> {
                    CommandOutcome(exitCode = 0, stdout = "", stderr = "")
                }
            }
        }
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

    private fun narration(): Pair<Path, Double> {
        // Exact-duration narration for script() (strict-engine
        // Phase 1 pre-render validation): the mock TTS word-rate
        // duration never matched the authored script duration.
        val sampleRate = 24_000
        val durationS = script().duration ?: 4.0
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
            val value = (12_000 * kotlin.math.sin(2.0 * kotlin.math.PI * 220.0 * index / sampleRate)).toInt()
            buffer.putShort(value.toShort())
        }
        val bytes = buffer.array()
        val path = temp.resolve("narration.wav")
        Files.write(path, bytes)
        return path to WavAnalyzer().analyzeBytes(bytes).durationS
    }

    private fun probeJson(
        duration: Double,
        nbFrames: String = "120",
        width: Int = 1080,
        height: Int = 1920,
    ): String {
        val formatted = String.format(Locale.ROOT, "%.6f", duration)
        return """
            {"streams":[
              {"codec_type":"video","codec_name":"h264","width":$width,"height":$height,
               "r_frame_rate":"30/1","nb_frames":"$nbFrames","duration":"$formatted","pix_fmt":"yuv420p"},
              {"codec_type":"audio","codec_name":"aac","sample_rate":"48000","duration":"$formatted"}
            ],"format":{"bit_rate":"1450000","duration":"$formatted"}}
            """.trimIndent()
    }

    private fun service(stub: ScriptedRunner): RenderVideoService =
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
        )

    @Test
    fun `end to end render writes frames video and report`() {
        val (narrationWav, duration) = narration()
        val stub = ScriptedRunner(pngCount = 120, probeJson = probeJson(duration))
        val packageDir = temp.resolve("pkg")

        val outcome =
            service(stub).renderVideo(
                RenderVideoRequest(
                    script = script(),
                    slug = "concept-drop-mental",
                    narrationWav = narrationWav,
                    packageDir = packageDir,
                    chunkSize = 120,
                ),
            )

        assertEquals(120, outcome.plan.totalFrames)
        assertEquals(1, outcome.chunks.size)
        assertEquals(120, outcome.assembled.size)
        assertEquals(0, outcome.assembled.first().frame)
        assertEquals(119, outcome.assembled.last().frame)
        assertTrue(outcome.encode.executed)
        assertTrue(outcome.qa.gate, "${outcome.qa.items}")

        assertTrue(Files.isRegularFile(packageDir.resolve("frames").resolve("chunk-000").resolve("Frames.kt")))
        assertTrue(Files.isRegularFile(packageDir.resolve("frames").resolve("00000.png")))
        assertTrue(Files.isRegularFile(packageDir.resolve("frames").resolve("00119.png")))
        assertTrue(Files.isRegularFile(packageDir.resolve("frames").resolve("index.json")))
        assertTrue(Files.isRegularFile(packageDir.resolve("render.mp4")))
        assertTrue(Files.isRegularFile(packageDir.resolve("render_report.json")))

        val index =
            Json
                .parseToJsonElement(
                    Files.readString(packageDir.resolve("frames").resolve("index.json")),
                ).jsonObject
        assertEquals(120, index["frames"]?.jsonArray?.size)
    }

    @Test
    fun `qa gate failure returns the outcome instead of throwing`() {
        val (narrationWav, duration) = narration()
        val stub = ScriptedRunner(pngCount = 120, probeJson = probeJson(duration, nbFrames = "999"))

        val outcome =
            service(stub).renderVideo(
                RenderVideoRequest(
                    script = script(),
                    slug = "s",
                    narrationWav = narrationWav,
                    packageDir = temp.resolve("pkg"),
                    chunkSize = 120,
                ),
            )

        assertFalse(outcome.qa.gate)
        assertTrue(Files.isRegularFile(temp.resolve("pkg").resolve("render_report.json")))
    }

    @Test
    fun `missing narration is rejected up front`() {
        val stub = ScriptedRunner()

        assertFailsWith<IllegalArgumentException> {
            service(stub).renderVideo(
                RenderVideoRequest(
                    script = script(),
                    slug = "s",
                    narrationWav = temp.resolve("missing.wav"),
                    packageDir = temp.resolve("pkg"),
                ),
            )
        }
        assertTrue(stub.commands.isEmpty())
    }

    @Test
    fun `existing render lock aborts the run`() {
        val (narrationWav, _) = narration()
        val stub = ScriptedRunner(pngCount = 120)
        val packageDir = temp.resolve("pkg")
        Files.createDirectories(packageDir)
        val lock = packageDir.resolve("render.lock")
        Files.writeString(lock, "other-run")

        assertFailsWith<IllegalStateException> {
            service(stub).renderVideo(
                RenderVideoRequest(
                    script = script(),
                    slug = "s",
                    narrationWav = narrationWav,
                    packageDir = packageDir,
                    chunkSize = 120,
                ),
            )
        }

        assertTrue(Files.isRegularFile(lock))
        assertTrue(stub.commands.isEmpty())
    }

    @Test
    fun `lock is released after success and after failure`() {
        val (narrationWav, duration) = narration()
        val okStub = ScriptedRunner(pngCount = 120, probeJson = probeJson(duration))
        val okDir = temp.resolve("pkg-ok")
        service(okStub).renderVideo(
            RenderVideoRequest(
                script = script(),
                slug = "concept-drop-mental",
                narrationWav = narrationWav,
                packageDir = okDir,
                chunkSize = 120,
            ),
        )
        assertTrue(!Files.exists(okDir.resolve("render.lock")))

        val badStub = ScriptedRunner(pngCount = 119, probeJson = probeJson(duration))
        val badDir = temp.resolve("pkg-bad")
        assertFailsWith<IllegalStateException> {
            service(badStub).renderVideo(
                RenderVideoRequest(
                    script = script(),
                    slug = "concept-drop-mental",
                    narrationWav = narrationWav,
                    packageDir = badDir,
                    chunkSize = 120,
                ),
            )
        }
        assertTrue(!Files.exists(badDir.resolve("render.lock")))
    }

    @Test
    fun `resume skips chunks already rendered with matching sources`() {
        val (narrationWav, duration) = narration()
        val stub = ScriptedRunner(pngCount = 120, probeJson = probeJson(duration))
        val packageDir = temp.resolve("pkg")
        val chunkDir = packageDir.resolve("frames").resolve("chunk-000")
        Files.createDirectories(chunkDir)
        val roles =
            ThemeTokensLoader.paletteRoles(
                ThemeTokensLoader().loadBundled("riqueza_mental"),
            )
        val expected =
            FramesGenerator().generate(
                plan = FramePlanner().plan(script(), slug = "concept-drop-mental"),
                chunk =
                    com.rotalex.videostudio.core.domain.FrameChunk(
                        index = 0,
                        startFrame = 0,
                        frameCount = 120,
                    ),
                account = "riqueza_mental",
                themeAccount = "riqueza_mental",
                themeRoles = roles,
            )
        Files.writeString(chunkDir.resolve("Frames.kt"), expected)
        repeat(120) { index ->
            Files.write(chunkDir.resolve("frame-%03d.png".format(index)), pngBytes(1080, 1920))
        }

        val outcome =
            service(stub).renderVideo(
                RenderVideoRequest(
                    script = script(),
                    slug = "concept-drop-mental",
                    narrationWav = narrationWav,
                    packageDir = packageDir,
                    chunkSize = 120,
                    resume = true,
                ),
            )

        assertEquals(120, outcome.assembled.size)
        assertEquals(0, stub.commands.count { it.getOrNull(1) == "render" })
        assertTrue(outcome.qa.gate, "${outcome.qa.items}")
    }

    @Test
    fun `draft size and density drive qa dimension expectations`() {
        val (narrationWav, duration) = narration()
        val stub =
            ScriptedRunner(
                pngCount = 120,
                probeJson = probeJson(duration, width = 720, height = 1281),
                pngWidth = 720,
                pngHeight = 1281,
            )

        val outcome =
            service(stub).renderVideo(
                RenderVideoRequest(
                    script = script(),
                    slug = "concept-drop-mental",
                    narrationWav = narrationWav,
                    packageDir = temp.resolve("pkg-draft"),
                    chunkSize = 120,
                    density = 3,
                    size = "240x427",
                ),
            )

        assertTrue(outcome.qa.gate, "${outcome.qa.items}")
        assertEquals("720x1281", outcome.qa.resolution)
    }

    @Test
    fun `unknown card id is rejected before any package work`() {
        val (narrationWav, duration) = narration()
        val stub = ScriptedRunner(pngCount = 120, probeJson = probeJson(duration))
        val packageDir = temp.resolve("pkg-unknown-card")
        val badScript =
            script().copy(
                beats =
                    listOf(
                        Beat(
                            id = "mala",
                            role = "Definición",
                            tIn = 0.0,
                            tOut = 4.0,
                            onScreen = "nope/unknown-card",
                            onText = "hola",
                            voice = "hola",
                        ),
                    ),
            )

        val error =
            assertFailsWith<IllegalArgumentException> {
                service(stub).renderVideo(
                    RenderVideoRequest(
                        script = badScript,
                        slug = "concept-drop-mental",
                        narrationWav = narrationWav,
                        packageDir = packageDir,
                        chunkSize = 120,
                    ),
                )
            }

        assertTrue(error.message.orEmpty().contains("nope/unknown-card"), error.message)
        assertFalse(Files.exists(packageDir))
    }

    @Test
    fun `zero-frame beat is rejected before any package work`() {
        val (narrationWav, duration) = narration()
        val stub = ScriptedRunner(pngCount = 120, probeJson = probeJson(duration))
        val packageDir = temp.resolve("pkg-zero-frame")
        val zeroScript =
            script().copy(
                beats =
                    listOf(
                        Beat(
                            id = "definicion",
                            role = "Definición",
                            tIn = 0.0,
                            tOut = 2.5,
                            onScreen = "narrative/definition-card",
                            onText = "EL 92",
                            voice = "texto",
                        ),
                        Beat(
                            id = "tiny",
                            role = "Definición",
                            tIn = 2.5,
                            tOut = 2.51,
                            onScreen = "text/keyword-pop",
                            onText = "x",
                            voice = "texto",
                        ),
                        Beat(
                            id = "cierre",
                            role = "Por qué",
                            tIn = 2.51,
                            tOut = 4.0,
                            onScreen = "narrative/definition-card",
                            onText = "EL 92",
                            voice = "texto",
                        ),
                    ),
            )

        val error =
            assertFailsWith<IllegalArgumentException> {
                service(stub).renderVideo(
                    RenderVideoRequest(
                        script = zeroScript,
                        slug = "concept-drop-mental",
                        narrationWav = narrationWav,
                        packageDir = packageDir,
                        chunkSize = 120,
                    ),
                )
            }

        assertTrue(error.message.orEmpty().contains("tiny"), error.message)
        assertFalse(Files.exists(packageDir))
    }
}
