package com.rotalex.videostudio.spike

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.render.FastComposeRunner
import com.rotalex.videostudio.core.engine.render.FramePlanner
import com.rotalex.videostudio.core.engine.render.FramesGenerator
import com.rotalex.videostudio.core.engine.render.ThemeTokensLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import ma7moud3ly.fast.compose.interpreter.Interpreter
import ma7moud3ly.fast.compose.interpreter.SourceFile
import ma7moud3ly.fast.compose.interpreter.SourceProvider
import ma7moud3ly.fast.compose.ui.ComposeCode
import ma7moud3ly.fast.compose.ui.previews
import ma7moud3ly.fast.compose.ui.rememberComposeCode
import ma7moud3ly.fast.compose.ui.rememberFullRegistry
import org.jetbrains.skia.EncodedImageFormat
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Renders a real generated chunk (the exact source `FramesGenerator`
 * hands the fast-compose binary) through the KMP library interpreter
 * and, when the binary is available, compares pixels against the
 * binary render of the same frame.
 */
class GeneratedChunkRenderTest {

    @TempDir
    lateinit var temp: Path

    private fun repoRoot(): Path {
        var dir: Path? = Path.of("").toAbsolutePath()
        repeat(6) {
            val current = dir ?: return@repeat
            if (Files.isDirectory(current.resolve("render/cards/src/commonMain/kotlin"))) return current
            dir = current.parent
        }
        error("repo root not found from ${Path.of("").toAbsolutePath()}")
    }

    private fun script(): Script = Script(
        style = "concept-drop",
        account = "riqueza_mental",
        duration = 4.0,
        voiceWpm = 155,
        topic = "Atención",
        beats = listOf(
            Beat(
                id = "definicion",
                role = "Definición",
                tIn = 0.0,
                tOut = 2.0,
                onScreen = "narrative/definition-card",
                onText = "EL 92",
                voice = "El noventa y dos por ciento abandona antes temprano",
            ),
            Beat(
                id = "porque",
                role = "Por qué",
                tIn = 2.0,
                tOut = 4.0,
                onScreen = "text/keyword-pop",
                onText = "NO ES CAPACIDAD",
                voice = "Solo tres de diez lo sostienen cada semana",
            ),
        ),
    )

    private fun generatedChunk(): Pair<String, FrameChunk> {
        val plan = FramePlanner().plan(script(), "concept-drop-mental")
        val chunk = FrameChunk(index = 0, startFrame = plan.totalFrames / 4, frameCount = 1)
        val roles = ThemeTokensLoader.paletteRoles(
            ThemeTokensLoader().loadBundled("riqueza_mental"),
        )
        val source = FramesGenerator().generate(
            plan = plan,
            chunk = chunk,
            account = "riqueza_mental",
            themeAccount = "riqueza_mental",
            themeRoles = roles,
        )
        return source to chunk
    }

    /** Finds card sources by line-scanning declarations in `render:cards`. */
    private class CardSourceProvider(cardsRoot: Path) : SourceProvider {
        private data class Holder(val path: String, val text: String, val pkg: String)

        private val files: List<Holder> = Files.walk(cardsRoot).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".kt") }
                .map { file ->
                    val text = Files.readString(file)
                    val pkg = Regex("""(?m)^package\s+(\S+)""").find(text)?.groupValues?.get(1).orEmpty()
                    Holder(file.toString(), text, pkg)
                }
                .toList()
        }

        override suspend fun find(packageName: String, name: String): SourceFile? =
            findAll(packageName, name).firstOrNull()

        override suspend fun findAll(packageName: String, name: String): List<SourceFile> {
            if (!isProjectPackage(packageName)) return emptyList()
            val declaration = Regex(
                """(?m)^(?:data\s+|sealed\s+|enum\s+|value\s+|annotation\s+)?(?:class|object|interface|fun|val|var|typealias)\s+(?:<[^>]+>\s+)?(?:[\w]+\.)?${Regex.escape(name)}\b""",
            )
            return files
                .filter { it.pkg == packageName && declaration.containsMatchIn(it.text) }
                .map { SourceFile(it.path, it.text) }
        }

        override suspend fun isProjectPackage(packageName: String): Boolean =
            packageName.startsWith("com.rotalex.videostudio.render")
    }

    private fun renderWithLibrary(source: String): Triple<ByteArray, ComposeCode, String> {
        val provider = CardSourceProvider(repoRoot().resolve("render/cards/src/commonMain/kotlin"))
        var codeRef: ComposeCode? = null
        var entryDesc = "none"
        val scene = ImageComposeScene(width = 1080, height = 1920, density = Density(4f)) {
            val code = rememberComposeCode(source, path = "Frames.kt", sources = provider)
            codeRef = code
            val program = code.program
            if (program != null) {
                key(program) {
                    val registry = rememberFullRegistry()
                    val interpreter = remember(program, code.dependencies) {
                        Interpreter(program, registry, dependencies = code.dependencies)
                    }
                    val entry = interpreter.previews(program).firstOrNull()
                    entryDesc = entry?.let { "args=${it.arguments} config=${it.config}" } ?: "none"
                    if (entry != null) {
                        Box(
                            modifier = Modifier
                                .size(270.dp, 480.dp)
                                .background(if (entry.config.showBackground) Color.White else Color.Transparent),
                        ) {
                            interpreter.Render(entry.function, entry.arguments)
                        }
                    }
                }
            }
        }
        try {
            val deadline = System.currentTimeMillis() + 60_000
            while (System.currentTimeMillis() < deadline) {
                scene.render()
                val code = codeRef
                if (code != null && code.program != null && !code.isLoading) break
                Thread.sleep(100)
            }
            val code = assertNotNull(codeRef)
            assertTrue(code.diagnostics.isEmpty(), "diagnostics: ${code.diagnostics}")
            assertNotNull(code.program, "program stayed null")
            assertTrue(code.dependencies.isNotEmpty(), "no card sources were loaded")
            // The interpreter may need extra frames after parsing
            // before content is measured and drawn; capture only
            // once pixels are actually present (not a black surface).
            var lastBytes: ByteArray? = null
            while (System.currentTimeMillis() < deadline) {
                val image = scene.render()
                val data = assertNotNull(image.encodeToData(EncodedImageFormat.PNG))
                lastBytes = data.bytes
                if (meanBrightness(data.bytes) > 5.0) break
                Thread.sleep(100)
            }
            val bytes = assertNotNull(lastBytes)
            assertTrue(meanBrightness(bytes) > 5.0, "library capture stayed black")
            return Triple(bytes, code, entryDesc)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `library renders a real generated chunk`() {
        val (source, _) = generatedChunk()
        val (png, _, _) = renderWithLibrary(source)
        assertTrue(png.size > 500, "png too small (${png.size} bytes): likely blank")
    }

    @Test
    fun `library render matches the binary render`() {
        val (source, chunk) = generatedChunk()
        val root = repoRoot()
        val runner = FastComposeRunner(workspaceRoot = root)
        val binary = runner.resolveBinary()
        assumeTrue(binary != null, "fast-compose binary not available — pixel comparison skipped")

        val framesFile = temp.resolve("Frames.kt")
        Files.writeString(framesFile, source)
        val outDir = temp.resolve("binary-out")
        runner.render(
            framesFile = framesFile,
            outputDir = outDir,
            chunk = chunk,
            density = 4,
            size = "270x480",
            sourceRoots = listOf(root.resolve("render/cards/src/commonMain/kotlin")),
        )
        val binaryPng = Files.list(outDir).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".png") }.sorted().findFirst().orElse(null)
        }
        assertNotNull(binaryPng, "binary produced no PNG")

        val (libraryPng, _, entryDesc) = renderWithLibrary(source)
        val binaryBytes = Files.readAllBytes(binaryPng)
        val meanAbsDiff = meanAbsDiff(libraryPng, binaryBytes)
        assertTrue(
            meanAbsDiff <= 16.0,
            "mean abs pixel diff was $meanAbsDiff (threshold 16); " +
                "library ${describe(libraryPng)} entry=$entryDesc; binary ${describe(binaryBytes)}",
        )
    }

    private fun meanAbsDiff(left: ByteArray, right: ByteArray): Double {
        val a = decode(left)
        val b = decode(right)
        assertEquals(a.width, b.width, "widths differ")
        assertEquals(a.height, b.height, "heights differ")
        var total = 0.0
        var samples = 0
        var y = 0
        while (y < a.height) {
            var x = 0
            while (x < a.width) {
                val pa = a.getRGB(x, y)
                val pb = b.getRGB(x, y)
                total += abs(((pa shr 16) and 0xFF) - ((pb shr 16) and 0xFF)).toDouble()
                total += abs(((pa shr 8) and 0xFF) - ((pb shr 8) and 0xFF)).toDouble()
                total += abs((pa and 0xFF) - (pb and 0xFF)).toDouble()
                samples += 3
                x += 8
            }
            y += 8
        }
        return if (samples == 0) 0.0 else total / samples
    }

    private fun meanBrightness(bytes: ByteArray): Double {
        val image = decode(bytes)
        var total = 0L
        var sum = 0L
        var y = 0
        while (y < image.height) {
            var x = 0
            while (x < image.width) {
                val pixel = image.getRGB(x, y)
                sum += ((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)
                total++
                x += 16
            }
            y += 16
        }
        return if (total == 0L) 0.0 else sum.toDouble() / total / 3.0
    }

    private fun describe(bytes: ByteArray): String {
        val image = decode(bytes)
        var r = 0L
        var g = 0L
        var b = 0L
        var dark = 0L
        var total = 0L
        var y = 0
        while (y < image.height) {
            var x = 0
            while (x < image.width) {
                val pixel = image.getRGB(x, y)
                r += (pixel shr 16) and 0xFF
                g += (pixel shr 8) and 0xFF
                b += pixel and 0xFF
                if (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF) < 128) dark++
                total++
                x += 16
            }
            y += 16
        }
        return "meanRgb=(${r / total},${g / total},${b / total}) darkFrac=${dark.toDouble() / total}"
    }

    private fun decode(bytes: ByteArray): BufferedImage =
        assertNotNull(ImageIO.read(ByteArrayInputStream(bytes)))
}
