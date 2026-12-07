package com.rotalex.videostudio.core.engine.doctor

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ReferenceDoctorTest {
    @TempDir
    lateinit var temp: Path

    private val doctor = ReferenceDoctor()

    @Test
    fun `clean minimal payload has no findings`() {
        val report = doctor.check(payload())

        assertTrue(report.findings.isEmpty(), "${report.findings}")
        assertEquals(1, report.scripts)
        assertEquals(1, report.accounts)
    }

    @Test
    fun `series with unknown account and slug fail D1 and D2`() {
        val dir = payload()
        Files.writeString(
            dir.resolve("series").resolve("demo.yml"),
            """
            cuenta: ghost
            episodios:
              - n: 7
                guion_slug: ghost-slug
            """.trimIndent(),
        )

        val report = doctor.check(dir)

        val rules = report.findings.map { it.rule }
        assertTrue("D2-serie-cuenta" in rules, "$rules")
        val d1 = report.findings.single { it.rule == "D1-ep-slug" }
        assertTrue(d1.detail.contains("ghost-slug"))
        assertTrue(d1.detail.contains("EP7"))
    }

    @Test
    fun `vault manual entries fail D3 on account and type`() {
        val dir = payload()
        val boveda = Files.createDirectories(dir.resolve("boveda"))
        Files.writeString(
            boveda.resolve("manual.yml"),
            """
            - cuenta: ghost
              tipo: hook
            - cuenta: demo
              tipo: otro
            """.trimIndent(),
        )

        val rules = doctor.check(dir).findings.map { it.rule }

        assertTrue("D3-manual-cuenta" in rules, "$rules")
        assertTrue("D3-manual-tipo" in rules, "$rules")
    }

    @Test
    fun `vault manual as a map fails D3-manual-estructura`() {
        val dir = payload()
        val boveda = Files.createDirectories(dir.resolve("boveda"))
        Files.writeString(boveda.resolve("manual.yml"), "cuenta: demo\n")

        val rules = doctor.check(dir).findings.map { it.rule }

        assertTrue("D3-manual-estructura" in rules, "$rules")
    }

    @Test
    fun `missing bio html fails D4-bio-html`() {
        val dir = payload()
        Files.delete(dir.resolve("bio").resolve("demo.html"))

        val rules = doctor.check(dir).findings.map { it.rule }

        assertTrue("D4-bio-html" in rules, "$rules")
    }

    @Test
    fun `empty bio field fails D4-bio-campo`() {
        val dir = payload()
        Files.writeString(
            dir.resolve("cuentas.yml"),
            """
            cuentas:
              - id: demo
            bio_por_cuenta:
              demo:
                handle: ""
                bio: Hola
                oferta: Sesiones
            """.trimIndent(),
        )

        val rules = doctor.check(dir).findings.map { it.rule }

        assertTrue("D4-bio-campo" in rules, "$rules")
    }

    @Test
    fun `missing bio entry fails D4-bio-falta`() {
        val dir = payload()
        Files.writeString(dir.resolve("cuentas.yml"), "cuentas:\n  - id: demo\n")

        val rules = doctor.check(dir).findings.map { it.rule }

        assertTrue("D4-bio-falta" in rules, "$rules")
    }

    @Test
    fun `orphan dub fails D5-dub-huerfano`() {
        val dir = payload()
        val dubs = Files.createDirectories(dir.resolve("guiones-dub"))
        Files.writeString(dubs.resolve("guion-ghost-story-dubptbr.yaml"), "")

        val rules = doctor.check(dir).findings.map { it.rule }

        assertTrue("D5-dub-huerfano" in rules, "$rules")
    }

    @Test
    fun `unknown metric slug fails D6-metricas-slug`() {
        val dir = payload()
        val metricas = Files.createDirectories(dir.resolve("metricas"))
        Files.writeString(
            metricas.resolve("metricas.csv"),
            "fecha,slug,vistas\n2026-01-01,ghost-slug,10\n2026-01-02,alpha-demo,20\n",
        )

        val findings = doctor.check(dir).findings.filter { it.rule.startsWith("D6") }

        assertEquals(1, findings.size)
        assertTrue(findings.single().detail.contains("ghost-slug"))
    }

    @Test
    fun `calendar unknown slug and package fail D7`() {
        val dir = payload()
        val reportes = Files.createDirectories(dir.resolve("reportes"))
        Files.writeString(
            reportes.resolve("calendario.json"),
            """{"plan":[{"fecha":"2026-01-01","slug":"ghost-slug","carpeta":"ghost-pkg"}]}""",
        )

        val rules = doctor.check(dir).findings.map { it.rule }

        assertTrue("D7-calendario-slug" in rules, "$rules")
        assertTrue("D7-calendario-paquete" in rules, "$rules")
    }

    @Test
    fun `manifests fail D8 on missing script and unreadable json`() {
        val dir = payload()
        val pkg = Files.createDirectories(dir.resolve("salidas").resolve("pkgx"))
        Files.writeString(pkg.resolve("manifest.json"), """{"guion":{"file":"guion-missing.yaml"}}""")
        val bad = Files.createDirectories(dir.resolve("salidas").resolve("pkgbad"))
        Files.writeString(bad.resolve("manifest.json"), "{nope")

        val rules = doctor.check(dir).findings.map { it.rule }

        assertTrue("D8-manifest-guion" in rules, "$rules")
        assertTrue("D8-manifest-parse" in rules, "$rules")
    }

    @Test
    fun `the recovered payload shape matches the legacy golden counts`() {
        val dir = temp.resolve("payload")
        Files.createDirectories(dir.resolve("guiones"))
        Files.createDirectories(dir.resolve("series"))
        Files.createDirectories(dir.resolve("bio"))
        Files.createDirectories(dir.resolve("boveda"))
        Files.createDirectories(dir.resolve("metricas"))
        Files.createDirectories(dir.resolve("guiones-dub"))
        Files.createDirectories(dir.resolve("reportes"))
        Files.createDirectories(dir.resolve("salidas").resolve("stat-rush-feroz"))

        val legacyDir = Path.of(assertNotNull(javaClass.getResource("/legacy")).toURI())
        Files.copy(legacyDir.resolve("cuentas.yml"), dir.resolve("cuentas.yml"))
        Files.list(legacyDir.resolve("series")).use { stream ->
            stream.forEach { Files.copy(it, dir.resolve("series").resolve(it.fileName.toString())) }
        }
        val scriptsDir = Path.of(assertNotNull(javaClass.getResource("/scripts")).toURI())
        Files.list(scriptsDir).use { stream ->
            stream.forEach { Files.copy(it, dir.resolve("guiones").resolve(it.fileName.toString())) }
        }
        for (accountId in listOf("estoico_diario", "mentalidad_feroz", "riqueza_mental")) {
            Files.writeString(dir.resolve("bio").resolve("$accountId.html"), "<html/>")
        }
        Files.writeString(
            dir.resolve("boveda").resolve("manual.yml"),
            """
            - cuenta: estoico_diario
              tipo: hook
            - cuenta: mentalidad_feroz
              tipo: cta
            - cuenta: riqueza_mental
              tipo: frase
            """.trimIndent(),
        )
        Files.writeString(
            dir.resolve("metricas").resolve("metricas.csv"),
            "fecha,slug,vistas\n2026-11-23,myth-tear-feroz,100\n",
        )
        Files.writeString(dir.resolve("guiones-dub").resolve("guion-myth-tear-mentalidad_feroz-dubptbr.yaml"), "")
        Files.writeString(
            dir.resolve("salidas").resolve("stat-rush-feroz").resolve("manifest.json"),
            """{"guion":{"file":"guion-stat-rush-mentalidad_feroz.yaml"}}""",
        )

        val report = doctor.check(dir)

        assertEquals(6, report.scripts)
        assertEquals(3, report.accounts)
        assertTrue(report.findings.isEmpty(), "${report.findings}")
    }

    private fun payload(): Path {
        val dir = temp.resolve("payload")
        Files.createDirectories(dir.resolve("guiones"))
        Files.createDirectories(dir.resolve("series"))
        Files.createDirectories(dir.resolve("bio"))
        Files.createDirectories(dir.resolve("salidas"))
        Files.writeString(
            dir.resolve("cuentas.yml"),
            """
            cuentas:
              - id: demo
            bio_por_cuenta:
              demo:
                handle: "@demo"
                bio: Hola
                oferta: Sesiones
            """.trimIndent(),
        )
        Files.writeString(dir.resolve("bio").resolve("demo.html"), "<html/>")
        Files.writeString(dir.resolve("guiones").resolve("guion-alpha-demo.yaml"), "")
        Files.writeString(
            dir.resolve("series").resolve("demo.yml"),
            """
            cuenta: demo
            episodios:
              - n: 1
                guion_slug: alpha-demo
            """.trimIndent(),
        )
        return dir
    }
}
