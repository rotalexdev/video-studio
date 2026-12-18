package com.rotalex.videostudio.render

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.assertTrue

/**
 * Visual golden gate for all registry cards at fixed phases.
 *
 * Renders every card id through the real fast-compose binary (same
 * dispatch path as production: SceneRenderer + CardRegistry with a
 * synthetic one-cue scene, fixed demo account, CardPalette.Default)
 * at density 1, phases 0.25 / 0.6 / 1.0 (frame indexes 7 / 17 / 29 of
 * a 30-frame cue; phase 0 never occurs inside a cue), 270x480, and
 * compares against committed goldens in src/jvmTest/resources/golden.
 * On-screen text is empty, so each card renders its built-in default
 * content — goldens stay stable and lock composition, not copy.
 *
 * Known interpreter limitation (see docs/fastcompose-api-probe.md):
 * goldens lock fast-compose interpreter output, not JVM truth.
 * Count/gauge cards golden-render only the bare % suffix because
 * String.toDoubleOrNull is a stand-in there; JVM tests remain the
 * source of truth for count-up behavior. Do not "fix" cards for this.
 *
 * Update mode: set UPDATE_GOLDENS=1 to rewrite goldens from the
 * current render (test then passes). Without it any mismatch fails.
 * Tolerance (declared): dimensions must match exactly; mean absolute
 * per-channel difference <= 2.0; at most 0.5% of pixels may differ by
 * more than 16 in any channel. Host font metrics may vary slightly;
 * composition changes must not.
 *
 * Skipped (JUnit assumption) when no fast-compose binary is found:
 * FAST_COMPOSE_BIN env, else tools/fast-compose/bin/fast-compose
 * under the repo root. CI acceptance installs the pinned binary.
 */
class CardGoldenTest {
    @Test
    fun `all cards match their goldens at fixed phases`() {
        val binary = findBinary()
        assumeTrue(binary != null, "fast-compose binary not found; golden gate skipped")
        val moduleDir = findModuleDir()
        val updateGoldens = System.getenv("UPDATE_GOLDENS") == "1"
        val goldenDir = moduleDir.resolve("src/jvmTest/resources/golden")
        val workDir = Files.createTempDirectory("card-golden").toFile()
        try {
            val outDir = renderAllPhases(binary!!, moduleDir, workDir)
            val expected = expectedGoldens()
            if (updateGoldens) {
                goldenDir.mkdirs()
                for (entry in expected) {
                    val rendered = renderedFile(outDir, entry)
                    assertTrue(rendered.isFile, "missing rendered golden source: ${entry.goldenName}")
                    rendered.copyTo(File(goldenDir, "${entry.goldenName}.png"), overwrite = true)
                }
                return
            }
            val failures = collectFailures(moduleDir, goldenDir, outDir, expected)
            assertTrue(
                failures.isEmpty(),
                "golden mismatches (${failures.size}):\n" + failures.joinToString("\n"),
            )
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun renderAllPhases(
        binary: File,
        moduleDir: File,
        workDir: File,
    ): File {
        val outDir = File(workDir, "out")
        outDir.mkdirs()
        val cardSources = moduleDir.resolve("src/commonMain/kotlin").absolutePath
        val domainSources = moduleDir.resolve("../../core/domain/src/commonMain/kotlin").canonicalPath
        // One source file per phase (85 previews each): a single
        // 255-preview file renders too slowly / writes too late
        // in the pinned binary, per-phase files do not.
        for (phase in GOLDEN_PHASES) {
            val sourceFile = File(workDir, "GoldenFrames-p${phase.tag}.kt")
            sourceFile.writeText(goldenSource(phase))
            val phaseOutDir = File(outDir, "p${phase.tag}")
            phaseOutDir.mkdirs()
            val command =
                listOf(
                    binary.absolutePath,
                    "render",
                    sourceFile.absolutePath,
                    "-o",
                    phaseOutDir.absolutePath,
                    "--density",
                    "1",
                    "--size",
                    "270x480",
                    "--wait",
                    "0",
                    "--no-progress",
                    "--source-root",
                    cardSources,
                    "--source-root",
                    domainSources,
                    "--json",
                )
            val process = ProcessBuilder(command).redirectErrorStream(true).start()
            val output = process.inputStream.readBytes().decodeToString()
            val exitCode = process.waitFor()
            assertTrue(
                exitCode == 0,
                "fast-compose render failed (phase p${phase.tag}):\n" + output.takeLast(3000),
            )
        }
        return outDir
    }

    private fun collectFailures(
        moduleDir: File,
        goldenDir: File,
        outDir: File,
        expected: List<ExpectedGolden>,
    ): List<String> {
        val failures = mutableListOf<String>()
        val actualDir = File(moduleDir, "build/golden-actual")
        for (entry in expected) {
            val goldenName = entry.goldenName
            val golden = File(goldenDir, "$goldenName.png")
            val actual = renderedFile(outDir, entry)
            val failure =
                when {
                    !golden.isFile -> "$goldenName: golden missing"
                    !actual.isFile -> "$goldenName: rendered PNG missing"
                    else -> {
                        val report = comparePngs(golden, actual)
                        if (report != null) {
                            actualDir.mkdirs()
                            actual.copyTo(File(actualDir, "$goldenName.png"), overwrite = true)
                            "$goldenName: $report"
                        } else {
                            null
                        }
                    }
                }
            if (failure != null) {
                failures += failure
            }
        }
        return failures
    }

    private data class ExpectedGolden(
        val goldenName: String,
        val previewName: String,
        val phaseTag: String,
    )

    private fun expectedGoldens(): List<ExpectedGolden> {
        val result = mutableListOf<ExpectedGolden>()
        for (id in CardRegistry.ids.sorted()) {
            for (phase in GOLDEN_PHASES) {
                val goldenName = id.replace('/', '-') + "-p" + phase.tag
                val previewName = "Golden_" + id.replace('/', '_').replace('-', '_') + "_p" + phase.tag
                result += ExpectedGolden(goldenName, previewName, phase.tag)
            }
        }
        return result
    }

    private fun renderedFile(
        outDir: File,
        entry: ExpectedGolden,
    ): File {
        return File(
            outDir,
            "p${entry.phaseTag}/GoldenFrames-p${entry.phaseTag}-${entry.previewName}.png",
        )
    }

    private fun comparePngs(
        golden: File,
        actual: File,
    ): String? {
        val expectedImg = ImageIO.read(golden)
        val actualImg = ImageIO.read(actual)
        return when {
            expectedImg == null -> "golden unreadable"
            actualImg == null -> "actual unreadable"
            expectedImg.width != actualImg.width || expectedImg.height != actualImg.height ->
                "dimensions ${expectedImg.width}x${expectedImg.height} vs ${actualImg.width}x${actualImg.height}"
            else -> diffReport(expectedImg, actualImg)
        }
    }

    private fun diffReport(
        expectedImg: BufferedImage,
        actualImg: BufferedImage,
    ): String? {
        var totalDiff = 0.0
        var diffPixels = 0
        val pixels = expectedImg.width * expectedImg.height
        for (y in 0 until expectedImg.height) {
            for (x in 0 until expectedImg.width) {
                val e = expectedImg.getRGB(x, y)
                val a = actualImg.getRGB(x, y)
                val dr = abs(((e shr 16) and 0xFF) - ((a shr 16) and 0xFF))
                val dg = abs(((e shr 8) and 0xFF) - ((a shr 8) and 0xFF))
                val db = abs((e and 0xFF) - (a and 0xFF))
                totalDiff += (dr + dg + db) / 3.0
                if (dr > 16 || dg > 16 || db > 16) {
                    diffPixels++
                }
            }
        }
        val mean = totalDiff / pixels
        val pct = diffPixels * 100.0 / pixels
        return if (mean > MAX_MEAN_DIFF || pct > MAX_DIFF_PIXEL_PERCENT) {
            "meanDiff=%.3f pctDiff=%.3f".format(mean, pct)
        } else {
            null
        }
    }

    private fun findBinary(): File? {
        val fromEnv = System.getenv("FAST_COMPOSE_BIN")?.let { File(it) }?.takeIf { it.isFile }
        val fromTools =
            findRepoRoot()
                ?.resolve("tools/fast-compose/bin/fast-compose")
                ?.takeIf { it.isFile }
        return fromEnv ?: fromTools
    }

    private fun findRepoRoot(): File? {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        return null
    }

    private fun findModuleDir(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "src/commonMain/kotlin/com/rotalex/videostudio/render/CardRegistry.kt").isFile) return dir
            dir = dir.parentFile
        }
        return File(System.getProperty("user.dir"))
    }

    private data class GoldenPhase(
        val tag: String,
        val frame: Int,
    )

    private fun goldenSource(phase: GoldenPhase): String {
        val sb = StringBuilder()
        sb.append(GOLDEN_SOURCE_HEADER)
        for (id in CardRegistry.ids.sorted()) {
            val previewName = "Golden_" + id.replace('/', '_').replace('-', '_') + "_p" + phase.tag
            sb.append(
                GOLDEN_SOURCE_TEMPLATE
                    .replace("__NAME__", previewName)
                    .replace("__ID__", id)
                    .replace("__FRAME__", phase.frame.toString()),
            )
        }
        return sb.toString()
    }

    private companion object {
        const val MAX_MEAN_DIFF: Double = 2.0
        const val MAX_DIFF_PIXEL_PERCENT: Double = 0.5

        val GOLDEN_PHASES: List<GoldenPhase> =
            listOf(
                GoldenPhase("25", (0.25f * 29f).roundToInt()),
                GoldenPhase("60", (0.6f * 29f).roundToInt()),
                GoldenPhase("100", 29),
            )

        // GOLDEN-TEMPLATE-BEGIN
        const val GOLDEN_SOURCE_HEADER: String = """package com.rotalex.videostudio.render

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

"""

        const val GOLDEN_SOURCE_TEMPLATE: String = """@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun __NAME__() {
    val scene = Scene(
        slug = "golden",
        account = "demo",
        themeAccount = "demo",
        cues = listOf(
            SceneCue(
                beatId = "golden",
                onScreen = "__ID__",
                onText = "",
                stack = emptyList(),
                startFrame = 0,
                endFrame = 29,
            ),
        ),
    )
    SceneRenderer.render(scene = scene, frameIndex = __FRAME__, registry = CardRegistry, palette = CardPalette.Default)
}

"""
        // GOLDEN-TEMPLATE-END
    }
}
