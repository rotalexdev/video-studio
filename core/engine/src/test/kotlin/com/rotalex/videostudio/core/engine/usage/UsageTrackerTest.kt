package com.rotalex.videostudio.core.engine.usage

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.io.TempDir

class UsageTrackerTest {

    @TempDir
    lateinit var root: Path

    private fun writeFile(dir: Path, name: String, bytes: Int) {
        Files.createDirectories(dir)
        Files.write(dir.resolve(name), ByteArray(bytes))
    }

    private fun writePackage(
        name: String,
        manifest: String,
        cacheEntries: Int? = null,
        audioFiles: List<Int> = emptyList(),
        renderBytes: Int? = null,
        covers: List<Int> = emptyList(),
        posters: List<Int> = emptyList(),
        publish: List<Int> = emptyList(),
    ): Path {
        val pkg = root.resolve("fabrica-guiones/salidas/$name")
        Files.createDirectories(pkg)
        Files.writeString(pkg.resolve("manifest.json"), manifest)
        if (cacheEntries != null) {
            Files.createDirectories(pkg.resolve("audio"))
            val entries = (0 until cacheEntries).joinToString(",") { "\"k$it\": {}" }
            Files.writeString(pkg.resolve("audio/cache.json"), "{$entries}")
        }
        audioFiles.forEachIndexed { index, size ->
            writeFile(pkg.resolve("audio"), "beat$index.wav", size)
        }
        if (renderBytes != null) {
            writeFile(pkg, "render.mp4", renderBytes)
        }
        covers.forEachIndexed { index, size -> writeFile(pkg.resolve("covers"), "c$index.png", size) }
        posters.forEachIndexed { index, size -> writeFile(pkg.resolve("posters"), "p$index.png", size) }
        publish.forEachIndexed { index, size -> writeFile(pkg.resolve("publish"), "k$index.txt", size) }
        return pkg
    }

    @Test
    fun `package stock and platform totals derive from disk`() {
        val pkgA = writePackage(
            name = "pkg-a",
            manifest = """
                {"audio": {"per_beat": {
                    "b1": {"duracion_s": 2.5, "frames": 75},
                    "b2": {"duracion_s": 1.25, "frames": 38}
                }}}
            """.trimIndent(),
            cacheEntries = 2,
            audioFiles = listOf(1000, 500),
            renderBytes = 2_097_152,
            covers = listOf(100),
            posters = listOf(200, 300),
            publish = listOf(50),
        )
        writePackage(
            name = "pkg-b",
            manifest = """{"audio": {"per_beat": {"b1": {"duracion_s": 1.0, "frames": 30}}}}""",
            audioFiles = listOf(700),
        )

        val radarDir = root.resolve("fabrica-guiones/radar")
        Files.createDirectories(radarDir)
        Files.writeString(
            radarDir.resolve("consultas.yml"),
            """
            por_cuenta:
              acc-a: ["q1", "q2"]
              acc-b: ["q3"]
            generales: ["g1", "g2"]
            """.trimIndent(),
        )
        Files.writeString(radarDir.resolve("2026-01-01_resultados.json"), "[]")
        Files.writeString(radarDir.resolve("2026-01-02_resultados.json"), "[]")
        val reportes = root.resolve("fabrica-guiones/reportes")
        Files.createDirectories(reportes)
        Files.writeString(reportes.resolve("verificacion-uno.json"), "{}")
        Files.writeString(reportes.resolve("otro.json"), "{}")

        val report = UsageTracker().build(root)

        assertEquals(2, report.packages.size)
        val a = report.packages[0]
        assertEquals("pkg-a", a.slug)
        assertEquals(2, a.beats)
        assertEquals(2, a.uniqueSyntheses)
        assertEquals(3.8, a.audioSeconds)
        // The audio dir stock includes cache.json itself, like the legacy tool.
        assertEquals(1500L + Files.size(pkgA.resolve("audio/cache.json")), a.audioBytes)
        assertEquals(3, a.audioFiles)
        assertEquals(113, a.renderFrames)
        assertEquals(2_097_152L, a.renderBytes)
        assertEquals(100L, a.coversBytes)
        assertEquals(1, a.covers)
        assertEquals(500L, a.postersBytes)
        assertEquals(2, a.posters)
        assertEquals(50L, a.publishBytes)
        assertEquals(1, a.publishFiles)

        val summary = report.summary
        assertEquals(2, summary.packages)
        assertEquals(2, summary.ttsUniqueSyntheses)
        assertEquals(4.8, summary.ttsSeconds)
        assertEquals(5, summary.webQueriesPerRadar)
        assertEquals(2, summary.webSnapshots)
        assertEquals(10, summary.webRadarSearchesEstimated)
        assertEquals(1, summary.webVerifierRuns)
        assertEquals(1, summary.renderMp4s)
        assertEquals(143, summary.renderFrames)
        assertEquals(2.0, summary.renderMb)
        assertEquals(0.0, summary.derivativesMb)
        assertEquals(0, summary.fails)
        assertEquals(0, summary.warnings)
    }

    @Test
    fun `malformed manifest packages are skipped`() {
        writePackage(name = "pkg-roto", manifest = "not json")
        writePackage(name = "pkg-ok", manifest = """{"audio": {"per_beat": {}}}""")

        val report = UsageTracker().build(root)

        assertEquals(listOf("pkg-ok"), report.packages.map { it.slug })
        assertEquals(0, report.packages[0].beats)
        assertEquals(0, report.summary.renderMp4s)
    }

    @Test
    fun `missing payload pieces produce a zeroed report`() {
        val report = UsageTracker().build(root.resolve("nada"))

        assertEquals(0, report.summary.packages)
        assertEquals(0, report.summary.webQueriesPerRadar)
        assertEquals(0.0, report.summary.platformMb)
        assertEquals(0.0, report.summary.ttsSeconds)
    }

    @Test
    fun `mb rounds to one decimal`() {
        assertEquals(2.0, UsageTracker.mb(2_097_152))
        assertEquals(1.5, UsageTracker.mb(1_572_864))
        assertEquals(0.0, UsageTracker.mb(100))
    }
}
