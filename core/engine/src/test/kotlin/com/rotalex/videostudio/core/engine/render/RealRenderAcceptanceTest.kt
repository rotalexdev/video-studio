package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.FrameIndex
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.engine.audio.BinaryLocator
import com.rotalex.videostudio.core.engine.audio.MockProvider
import com.rotalex.videostudio.core.engine.audio.VoiceProfileLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir

/**
 * Real-binary acceptance (§13): the full render chain against the
 * actual fast-compose and ffmpeg/ffprobe binaries. Gated by
 * assumptions so ordinary builds without binaries skip cleanly; the
 * CI `acceptance` job always provides them (pinned download), and
 * any machine with `FAST_COMPOSE_BIN` set (or
 * `tools/fast-compose/bin/fast-compose`) plus ffmpeg on PATH runs it
 * for real.
 */
class RealRenderAcceptanceTest {

    @TempDir
    lateinit var temp: Path

    private fun script(durationS: Double): Script = Script(
        style = "concept-drop",
        account = "riqueza_mental",
        duration = durationS,
        voiceWpm = 155,
        topic = "Atención",
        beats = listOf(
            Beat(
                id = "definicion",
                role = "Definición",
                tIn = 0.0,
                tOut = durationS / 2,
                onScreen = "narrative/definition-card",
                onText = "EL 92",
                voice = "El noventa y dos por ciento abandona antes temprano",
            ),
            Beat(
                id = "porque",
                role = "Por qué",
                tIn = durationS / 2,
                tOut = durationS,
                onScreen = "text/keyword-pop",
                onText = "NO ES CAPACIDAD",
                voice = "Solo tres de diez lo sostienen cada semana",
            ),
        ),
    )

    private fun narration(): Pair<Path, Double> {
        val voice = VoiceProfileLoader().loadBundled().first()
        val bytes = runBlocking {
            MockProvider(listOf(voice)).synthesize(
                TtsRequest(text = "uno dos tres cuatro cinco seis", voice = voice),
            ).audio
        }
        val path = temp.resolve("narration.wav")
        Files.write(path, bytes)
        return path to com.rotalex.videostudio.core.engine.audio.WavAnalyzer()
            .analyzeBytes(bytes).durationS
    }

    private fun assumeBinaries() {
        val fastCompose = System.getenv("FAST_COMPOSE_BIN")?.let { Path.of(it) }
        val toolsBin = temp.resolve("tools/fast-compose/bin/fast-compose")
        val located = fastCompose?.takeIf { Files.isExecutable(it) }
            ?: toolsBin.takeIf { Files.isExecutable(it) }
        assumeTrue(located != null, "FAST_COMPOSE_BIN not set to an executable — real acceptance skipped")
        assumeTrue(
            BinaryLocator.locate(
                "ffmpeg",
                configuredPath = System.getenv("FFMPEG_BIN")?.let { Path.of(it) },
            ) != null,
            "ffmpeg not found (PATH or FFMPEG_BIN) — real acceptance skipped",
        )
        assumeTrue(
            BinaryLocator.locate(
                "ffprobe",
                configuredPath = System.getenv("FFPROBE_BIN")?.let { Path.of(it) },
            ) != null,
            "ffprobe not found (PATH or FFPROBE_BIN) — real acceptance skipped",
        )
    }

    private fun renderTo(dir: Path): List<String> {
        val (narrationWav, narrationDuration) = narration()
        val expectedFrames = kotlin.math.round(narrationDuration * 30).toInt()
        val outcome = try {
            RenderVideoService(workspaceRoot = temp).renderVideo(
                RenderVideoRequest(
                    script = script(narrationDuration),
                    slug = "concept-drop-mental",
                    narrationWav = narrationWav,
                    packageDir = dir,
                ),
            )
        } catch (error: IllegalStateException) {
            val log = dir.resolve("frames").resolve("chunk-000").resolve("fast-compose.log")
            val logText = if (Files.isRegularFile(log)) Files.readString(log) else "(no fast-compose.log)"
            throw AssertionError("renderVideo failed: ${error.message}\n--- fast-compose.log ---\n$logText", error)
        }
        assertEquals(expectedFrames, outcome.plan.totalFrames)
        assertTrue(outcome.qa.gate, "${outcome.qa.items}")
        assertEquals("1080x1920", outcome.qa.resolution)
        assertTrue(Files.isRegularFile(dir.resolve("render.mp4")))
        val index = Json { ignoreUnknownKeys = true }.decodeFromString<FrameIndex>(
            Files.readString(dir.resolve("frames").resolve("index.json")),
        )
        assertEquals(expectedFrames, index.frames.size)
        return index.frames.map { it.sha256 }
    }

    @Test
    @Timeout(600)
    fun `real binary renders the planned frames and passes QA`() {
        assumeBinaries()
        val started = System.nanoTime()
        val hashes = renderTo(temp.resolve("pkg"))
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        println("real render ${hashes.size} frames elapsed: ${elapsedMs}ms")
        assertTrue(elapsedMs < 240_000, "real render too slow: ${elapsedMs}ms for ${hashes.size} frames")
    }

    @Test
    @Timeout(900)
    fun `two real renders produce identical assembled frame hashes`() {
        assumeBinaries()
        val first = renderTo(temp.resolve("pkg-a"))
        val second = renderTo(temp.resolve("pkg-b"))
        assertEquals(first, second)
    }
}
