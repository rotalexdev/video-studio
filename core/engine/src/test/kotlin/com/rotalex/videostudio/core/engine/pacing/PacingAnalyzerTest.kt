package com.rotalex.videostudio.core.engine.pacing

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class PacingAnalyzerTest {

    @TempDir
    lateinit var root: Path

    private fun beat(
        id: String,
        role: String,
        tIn: Double,
        tOut: Double,
        voice: String,
    ): Beat = Beat(id = id, role = role, tIn = tIn, tOut = tOut, voice = voice)

    private fun cleanScript(): Script = Script(
        style = "story-turn",
        account = "acc-a",
        beats = listOf(
            beat("b1", "hook", 0.0, 2.0, "esto cambiara tu dia"),
            beat("b2", "dato", 2.0, 5.0, "la clave es la constancia diaria"),
            beat("b3", "cta", 5.0, 7.0, "guarda este video ahora"),
        ),
    )

    @Test
    fun `clean script scores 100 low risk with no findings`() {
        val analyzer = PacingAnalyzer(maxWordsProvider = { 18 })

        val (findings, analysis) = analyzer.analyze("tema-acc-a", cleanScript(), wpmRef = 150.0)

        assertTrue(findings.isEmpty(), findings.toString())
        assertEquals(100, analysis.score)
        assertEquals("low", analysis.risk)
        assertEquals(3, analysis.beats)
        assertEquals(4, analysis.hookWords)
        assertEquals(1.6, analysis.hookEstimatedS)
        assertEquals(7.0, analysis.plannedDurationS)
        assertEquals("acc-a", analysis.account)
        assertEquals("story-turn", analysis.style)
    }

    @Test
    fun `hook over the bible word limit fails P1`() {
        val analyzer = PacingAnalyzer(maxWordsProvider = { 3 })
        val script = cleanScript()

        val (findings, analysis) = analyzer.analyze("tema-acc-a", script, wpmRef = 150.0)

        assertEquals(listOf("P1-hook-largo"), findings.map { it.rule })
        assertEquals("FAIL", findings.single().severity)
        assertTrue(findings.single().detail.contains("max 3"), findings.single().detail)
        assertEquals(90, analysis.score)
        assertEquals("low", analysis.risk)
        assertEquals(1, analysis.fails)
    }

    @Test
    fun `hook estimated over three seconds warns when words fit the bible`() {
        val analyzer = PacingAnalyzer(maxWordsProvider = { 30 })
        val script = Script(
            style = "story-turn",
            account = "acc-a",
            beats = listOf(
                beat("b1", "hook", 0.0, 4.0, "uno dos tres cuatro cinco seis"),
                beat("b2", "cta", 4.0, 6.0, "guarda esto"),
            ),
        )

        val (findings, analysis) = analyzer.analyze("tema-acc-a", script, wpmRef = 100.0)

        assertEquals(listOf("P1-hook-estimado"), findings.map { it.rule })
        assertEquals("AVISO", findings.single().severity)
        assertTrue(findings.single().detail.contains("3.6s"), findings.single().detail)
        assertEquals(95, analysis.score)
    }

    @Test
    fun `broken timeline fails P2 twice and keeps source order`() {
        val analyzer = PacingAnalyzer(maxWordsProvider = { 18 })
        val script = Script(
            style = "story-turn",
            account = "acc-a",
            beats = listOf(
                beat("b1", "hook", 0.0, 3.0, "uno dos"),
                beat("b2", "dato", 2.0, 2.0, "tres cuatro"),
                beat("b3", "cta", 3.0, 5.0, "guarda esto"),
            ),
        )

        val (findings, analysis) = analyzer.analyze("tema-acc-a", script, wpmRef = 150.0)

        assertEquals(listOf("P2-timeline-rota", "P2-timeline-rota"), findings.map { it.rule })
        assertTrue(findings[0].detail.contains("b2"), findings[0].detail)
        assertEquals(80, analysis.score)
        assertEquals("medium", analysis.risk)
        assertEquals(5.0, analysis.plannedDurationS)
    }

    @Test
    fun `long beat numeric density closing and opening role warn independently`() {
        val analyzer = PacingAnalyzer(maxWordsProvider = { 18 })
        val script = Script(
            style = "method-steps",
            account = "acc-a",
            beats = listOf(
                beat("b1", "intro", 0.0, 10.0, "hay 3 claves y 2 errores"),
                beat("b2", "dato", 10.0, 12.0, "con 5 minutos diarios"),
                beat("b3", "cierre", 12.0, 14.0, "en 7 dias lo notas"),
            ),
        )

        val (findings, analysis) = analyzer.analyze("tema-acc-a", script, wpmRef = 150.0)

        assertEquals(
            listOf("P2-beat-largo", "P3-densidad", "P4-cierre", "P5-hook-rol"),
            findings.map { it.rule },
        )
        assertTrue(findings.all { it.severity == "AVISO" })
        assertEquals(80, analysis.score)
        assertEquals(4, analysis.warnings)
    }

    @Test
    fun `stat-rush style is exempt from numeric density`() {
        val analyzer = PacingAnalyzer(maxWordsProvider = { 18 })
        val script = Script(
            style = "stat-rush",
            account = "acc-a",
            beats = listOf(
                beat("b1", "cifra", 0.0, 2.0, "9 de cada 10 fallan"),
                beat("b2", "dato", 2.0, 4.0, "en 30 dias"),
                beat("b3", "cta", 4.0, 6.0, "guarda esto"),
            ),
        )

        val (findings, _) = analyzer.analyze("tema-acc-a", script, wpmRef = 150.0)

        assertTrue(findings.none { it.rule == "P3-densidad" }, findings.toString())
    }

    @Test
    fun `empty beats fail P2-sin-beats with zero score`() {
        val analyzer = PacingAnalyzer(maxWordsProvider = { 18 })
        val script = Script(style = "story-turn", account = "acc-a", beats = emptyList())

        val (findings, analysis) = analyzer.analyze("tema-acc-a", script, wpmRef = 150.0)

        assertEquals(listOf("P2-sin-beats"), findings.map { it.rule })
        assertEquals(0, analysis.score)
        assertEquals("high", analysis.risk)
    }

    @Test
    fun `wpm by account averages only sha-matching current packages`() {
        val fabrica = root.resolve("fabrica-guiones")
        val guiones = fabrica.resolve("guiones")
        val salidas = fabrica.resolve("salidas")
        Files.createDirectories(guiones)
        val scriptFile = guiones.resolve("guion-tema_acc-a.yaml")
        val scriptText = "estilo: story-turn\ncuenta: acc-a\n"
        Files.writeString(scriptFile, scriptText)
        val sha = MessageDigest.getInstance("SHA-256")
            .digest(scriptText.toByteArray())
            .joinToString("") { "%02x".format(it) }

        fun manifest(dir: String, shaValue: String, wpm: Double?, malformed: Boolean = false) {
            val pkg = salidas.resolve(dir)
            Files.createDirectories(pkg)
            val text = if (malformed) {
                "not json"
            } else {
                val voz = if (wpm == null) "{}" else """{"wpm_est": $wpm}"""
                """{"guion": {"file": "guion-tema_acc-a.yaml", "sha256": "$shaValue", """ +
                    """"cuenta": "acc-a"}, "voz": $voz}"""
            }
            Files.writeString(pkg.resolve("manifest.json"), text)
        }

        manifest("pkg-a", sha, 140.0)
        manifest("pkg-b", sha, 160.0)
        manifest("pkg-stale", "0".repeat(64), 999.0)
        manifest("pkg-broken", sha, 120.0, malformed = true)

        assertEquals(mapOf("acc-a" to 150.0), PacingAnalyzer.wpmByAccount(root))
    }

    @Test
    fun `analyzeAll aggregates summary counts`() {
        val analyzer = PacingAnalyzer(maxWordsProvider = { 18 })
        val report = analyzer.analyzeAll(
            scripts = listOf(
                "limpio-acc-a" to cleanScript(),
                "vacio-acc-a" to Script(style = "story-turn", account = "acc-a"),
            ),
            wpmByAccount = emptyMap(),
        )

        assertEquals(2, report.summary.scripts)
        assertEquals(1, report.summary.highRisk)
        assertEquals(0, report.summary.mediumRisk)
        assertEquals(50.0, report.summary.averageScore)
        assertEquals(1, report.summary.fails)
        assertEquals(0, report.summary.warnings)
        assertEquals(150.0, report.analyses.getValue("limpio-acc-a").wpmRef)
    }
}
