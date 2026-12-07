package com.rotalex.videostudio.core.engine.board

import com.rotalex.videostudio.core.engine.script.BibleLintService
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BoardBuilderTest {
    @TempDir
    lateinit var temp: Path

    private val builder = BoardBuilder()

    @Test
    fun `empty payload produces the empty board`() {
        val report = builder.build(emptyPayload())

        assertEquals(0, report.matrix.accounts)
        assertEquals(0, report.matrix.scripts)
        assertTrue(report.matrix.current.isEmpty())
        assertTrue(report.matrix.withoutPackage.isEmpty())
        assertTrue(report.series.isEmpty())
        assertNull(report.data)
        assertNull(report.vault)
        assertNull(report.radar)
        assertEquals(4, report.protection.size)
        assertTrue(report.protection.values.all { it == 0 })
        assertEquals(0, report.metricsRows)
        assertEquals(20, report.newLayer.size)
        assertTrue(report.newLayer.values.all { it == 0 })
        assertNull(report.openFailures)
        assertTrue(report.findings.isEmpty())
    }

    @Test
    fun `script without a current package is listed withoutPackage`() {
        val dir = emptyPayload()
        Files.writeString(dir.resolve("guiones").resolve("guion-alpha-demo.yaml"), "estilo: concept-drop\n")

        val report = builder.build(dir)

        assertEquals(listOf("alpha-demo"), report.matrix.withoutPackage)
        assertTrue(report.matrix.current.isEmpty())
    }

    @Test
    fun `open fails become findings once with per-tool counts`() {
        val dir = emptyPayload()
        val reportes = dir.resolve("reportes")
        Files.writeString(
            reportes.resolve("anticolision.json"),
            """{"choques":[{"regla":"choque-1"}],"avisos":[{},{}]}""",
        )
        Files.writeString(
            reportes.resolve("voz_huella.json"),
            """{"hallazgos":[{"sev":"FAIL","regla":"voz-x"},{"sev":"AVISO"}]}""",
        )
        Files.writeString(
            reportes.resolve("doctor.json"),
            """{"hallazgos":[{"sev":"FAIL","regla":"doc-x","detalle":"broken ref"}]}""",
        )

        val report = builder.build(dir)

        assertEquals(
            listOf("T-abierto-anticolision", "T-abierto-voz_huella", "T-nuevo-doctor"),
            report.findings.map { it.rule },
        )
        assertEquals("choque-1", report.findings.first().detail)
        assertEquals(
            mapOf("anticolision" to 1, "voz_huella" to 1, "doctor" to 1),
            report.openFailures,
        )
        assertEquals(1, report.protection["anticolision"])
        assertEquals(1, report.newLayer["doctor"])
    }

    @Test
    fun `unparseable series file becomes a T-series-parse finding`() {
        val dir = emptyPayload()
        Files.writeString(dir.resolve("series").resolve("bad.yml"), "cuenta: [unclosed\n")

        val report = builder.build(dir)

        assertEquals(listOf("T-series-parse"), report.findings.map { it.rule })
        assertTrue(report.series.isEmpty())
    }

    @Test
    fun `the recovered payload shape matches the legacy golden board`() {
        val report = builder.build(goldenPayload())

        assertEquals(3, report.matrix.accounts)
        assertEquals(6, report.matrix.scripts)
        assertEquals(
            listOf(
                "concept-drop-mental",
                "method-steps-diario",
                "myth-tear-feroz",
                "objection-chat-mental",
                "stat-rush-feroz",
                "story-turn-diario",
            ),
            report.matrix.current,
        )
        assertTrue(report.matrix.withoutPackage.isEmpty())

        assertEquals(listOf("estoico_diario", "mentalidad_feroz", "riqueza_mental"), report.series.map { it.account })
        assertEquals(
            listOf("Diario estoico", "La estructura paga", "Señales de riqueza mental"),
            report.series.map { it.name },
        )
        assertTrue(report.series.all { it.episodes == listOf("paq", "paq", "brief") }, "${report.series}")

        assertEquals(mapOf("SIN FUENTE" to 3, "INTERNA" to 1, "DUDOSA" to 2), report.data)
        assertEquals(21, report.vault?.pieces)
        assertEquals(1, report.vault?.reused)
        assertEquals("2026-11-22_resultados.json", report.radar?.snapshot)
        assertEquals(60, report.radar?.ideas)
        assertTrue(report.protection.values.all { it == 0 }, "${report.protection}")
        assertNotNull(report.brollWithoutCue)
        assertTrue(report.brollWithoutCue.toString().contains("concept-drop-mental"))
        assertEquals(0, report.metricsRows)
        assertEquals(20, report.newLayer.size)
        assertTrue(report.newLayer.values.all { it == 0 }, "${report.newLayer}")
        assertNull(report.openFailures)
        assertTrue(report.findings.isEmpty(), "${report.findings}")
    }

    private fun emptyPayload(): Path {
        val dir = temp.resolve("payload-${System.nanoTime()}")
        Files.createDirectories(dir.resolve("guiones"))
        Files.createDirectories(dir.resolve("series"))
        Files.createDirectories(dir.resolve("salidas"))
        Files.createDirectories(dir.resolve("reportes"))
        Files.createDirectories(dir.resolve("guiones-dub"))
        return dir
    }

    private fun goldenPayload(): Path {
        val dir = emptyPayload()
        Files.createDirectories(dir.resolve("radar"))
        Files.createDirectories(dir.resolve("metricas"))

        val legacyDir = Path.of(assertNotNull(javaClass.getResource("/legacy")).toURI())
        Files.copy(legacyDir.resolve("cuentas.yml"), dir.resolve("cuentas.yml"))
        Files.list(legacyDir.resolve("series")).use { stream ->
            stream.forEach { Files.copy(it, dir.resolve("series").resolve(it.fileName.toString())) }
        }

        val scriptsDir = Path.of(assertNotNull(javaClass.getResource("/scripts")).toURI())
        val scriptFiles = Files.list(scriptsDir).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".yaml") }.sorted().toList()
        }
        for (scriptFile in scriptFiles) {
            Files.copy(scriptFile, dir.resolve("guiones").resolve(scriptFile.fileName.toString()))
            val slug = BibleLintService.slugOf(scriptFile.fileName.toString())
            val pkg = Files.createDirectories(dir.resolve("salidas").resolve(slug))
            val sha = sha256(scriptFile)
            Files.writeString(
                pkg.resolve("manifest.json"),
                """{"guion":{"file":"${scriptFile.fileName}","sha256":"$sha"}}""",
            )
        }
        Files.writeString(dir.resolve("guiones-dub").resolve("guion-myth-tear-mentalidad_feroz-dubptbr.yaml"), "")

        val reportes = dir.resolve("reportes")
        Files.writeString(
            reportes.resolve("verificacion-2026-11-22.json"),
            """{"claims":[{"estado":"SIN FUENTE"},{"estado":"SIN FUENTE"},{"estado":"SIN FUENTE"},""" +
                """{"estado":"INTERNA"},{"estado":"DUDOSA"},{"estado":"DUDOSA"}]}""",
        )
        Files.writeString(
            reportes.resolve("boveda.json"),
            """{"piezas":21,"reutilizadas":1,"hallazgos":[{"sev":"AVISO","regla":"reuso"}]}""",
        )
        Files.writeString(reportes.resolve("anticolision.json"), """{"choques":[],"avisos":[]}""")
        Files.writeString(reportes.resolve("biblia_estilo.json"), """[{"fallos":[]}]""")
        Files.writeString(reportes.resolve("filtro_palabras.json"), """{"hallazgos":[],"n_terminos":71}""")
        Files.writeString(
            reportes.resolve("broll.json"),
            """{"cobertura_pct":0.0,"pendientes":[{"guion":"concept-drop-mental","beat":"definicion"}]}""",
        )
        Files.writeString(
            reportes.resolve("voz_huella.json"),
            """{"hallazgos":[{"sev":"AVISO"},{"sev":"AVISO"}]}""",
        )
        Files.writeString(reportes.resolve("doctor.json"), """{"hallazgos":[]}""")

        val ideas = (1..60).joinToString(",") { "1" }
        Files.writeString(
            dir.resolve("radar").resolve("2026-11-22_resultados.json"),
            """{"ideas":[$ideas],"busquedas":8}""",
        )
        Files.writeString(
            dir.resolve("metricas").resolve("metricas.csv"),
            "# comment\nfecha,slug,vistas\n",
        )
        return dir
    }

    private fun sha256(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
