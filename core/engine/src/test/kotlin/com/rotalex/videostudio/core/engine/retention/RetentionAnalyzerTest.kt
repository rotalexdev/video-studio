package com.rotalex.videostudio.core.engine.retention

import com.rotalex.videostudio.core.domain.Beat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RetentionAnalyzerTest {

    private fun beats() = listOf(
        Beat(id = "b1", role = "hook", tIn = 0.0, tOut = 3.0),
        Beat(id = "b2", role = "dato-clave", tIn = 3.0, tOut = 6.0),
        Beat(id = "b3", role = "cta", tIn = 6.0, tOut = 8.0),
        Beat(id = "b4", role = "extra", tIn = 8.0, tOut = 9.0),
    )

    @Test
    fun `drops map per beat and a strong drop warns with its role suggestion`() {
        val csv = """
            segundo,retencion_pct
            0,100
            1,98
            2,95
            3,90
            4,80
            5,65
            6,60
            7,55
            8,50
        """.trimIndent()

        val (findings, analysis) = RetentionAnalyzer().analyze("tema-acc", csv, beats())

        val result = analysis!!
        assertEquals(9, result.rows)
        assertEquals(50.0, result.finalRetentionPct)
        assertEquals("b2", result.worstBeatId)
        assertEquals(5.0, result.beats[0].dropPoints)
        assertEquals(25.0, result.beats[1].dropPoints)
        assertEquals(100.0, result.beats[0].pctStart)
        assertEquals(95.0, result.beats[0].pctEnd)
        assertEquals(3, result.beats[0].secondsWithData)
        // Last beat closes on its exact t_out second.
        assertEquals(1, result.beats[3].secondsWithData)
        assertEquals(50.0, result.beats[3].pctStart)
        assertEquals(0.0, result.beats[3].dropPoints)

        assertEquals(listOf("R2-drop-fuerte"), findings.map { it.rule })
        assertEquals("AVISO", findings.single().severity)
        assertTrue(findings.single().detail.contains("tema-acc/b2"), findings.single().detail)
        assertTrue(findings.single().detail.contains("25 pts"), findings.single().detail)
        assertTrue(findings.single().detail.contains("90% -> 65%"), findings.single().detail)
        assertTrue(findings.single().detail.contains("the fact loses"), findings.single().detail)
    }

    @Test
    fun `drop of exactly twenty points does not warn`() {
        val csv = """
            0,100
            2,80
        """.trimIndent()

        val (findings, analysis) = RetentionAnalyzer().analyze("tema-acc", csv, beats())

        assertTrue(findings.isEmpty(), findings.toString())
        assertEquals(20.0, analysis!!.beats[0].dropPoints)
    }

    @Test
    fun `beat without mapped seconds reports null drop`() {
        val csv = """
            0,100
            1,99
        """.trimIndent()

        val (_, analysis) = RetentionAnalyzer().analyze("tema-acc", csv, beats())

        val result = analysis!!
        assertEquals(null, result.beats[2].dropPoints)
        assertEquals(null, result.beats[2].pctStart)
        assertEquals(0, result.beats[2].secondsWithData)
        assertEquals("b1", result.worstBeatId)
    }

    @Test
    fun `malformed rows fail R3-formato and valid rows still analyze`() {
        val csv = """
            # comentario de exporte
            segundo,retencion_pct

            0,100
            roto,abc
            1,97.5
            2
        """.trimIndent()

        val (findings, analysis) = RetentionAnalyzer().analyze("tema-acc", csv, beats())

        assertEquals(listOf("R3-formato", "R3-formato"), findings.map { it.rule })
        assertTrue(findings.all { it.severity == "FAIL" })
        assertEquals(2, analysis!!.rows)
        assertEquals(97.5, analysis.finalRetentionPct)
    }

    @Test
    fun `empty curve and unknown slug fail before mapping`() {
        val analyzer = RetentionAnalyzer()

        val (emptyFindings, emptyAnalysis) = analyzer.analyze(
            "tema-acc",
            "segundo,retencion_pct\n# nada\n",
            beats(),
        )
        assertEquals(listOf("R3-vacio"), emptyFindings.map { it.rule })
        assertEquals(null, emptyAnalysis)

        val (slugFindings, slugAnalysis) = analyzer.analyze("fantasma", "0,100\n", null)
        assertEquals(listOf("R1-slug-roto"), slugFindings.map { it.rule })
        assertEquals(null, slugAnalysis)
    }

    @Test
    fun `unsorted rows are sorted before mapping`() {
        val csv = """
            2,95
            0,100
            1,98
        """.trimIndent()

        val (_, analysis) = RetentionAnalyzer().analyze("tema-acc", csv, beats())

        val result = analysis!!
        assertEquals(100.0, result.beats[0].pctStart)
        assertEquals(95.0, result.beats[0].pctEnd)
        assertEquals(95.0, result.finalRetentionPct)
    }

    @Test
    fun `role suggestions follow the legacy keyword order`() {
        assertTrue(RetentionAnalyzer.suggestionFor("hook-brutal").contains("hook loses"))
        assertTrue(RetentionAnalyzer.suggestionFor("DATO duro").contains("fact loses"))
        assertTrue(RetentionAnalyzer.suggestionFor("mito-urbano").contains("myth loses"))
        assertTrue(RetentionAnalyzer.suggestionFor("cta-final").contains("cta loses"))
        assertTrue(RetentionAnalyzer.suggestionFor("verdad-dura").contains("truth loses"))
        assertTrue(RetentionAnalyzer.suggestionFor("turn-inesperado").contains("turn loses"))
        assertTrue(RetentionAnalyzer.suggestionFor("tension-maxima").contains("tension loses"))
        // First keyword present in the legacy order wins.
        assertTrue(RetentionAnalyzer.suggestionFor("dato-con-hook").contains("hook loses"))
        assertEquals(
            RetentionAnalyzer.DEFAULT_SUGGESTION,
            RetentionAnalyzer.suggestionFor("cierre"),
        )
    }

    @Test
    fun `no curves reports the R0 aviso and passes counts`() {
        val report = RetentionAnalyzer().analyzeAll(emptyList(), emptyMap())

        assertEquals(0, report.summary.csvs)
        assertEquals(0, report.summary.analyzed)
        assertEquals(0, report.summary.fails)
        assertEquals(1, report.summary.warnings)
        assertEquals(listOf("R0-sin-datos"), report.findings.map { it.rule })
    }

    @Test
    fun `analyzeAll aggregates summaries across curves`() {
        val report = RetentionAnalyzer().analyzeAll(
            curves = listOf(
                "tema-acc" to "0,100\n1,60\n",
                "fantasma" to "0,100\n",
            ),
            beatsBySlug = mapOf("tema-acc" to beats()),
        )

        assertEquals(2, report.summary.csvs)
        assertEquals(1, report.summary.analyzed)
        assertEquals(1, report.summary.fails)
        assertEquals(1, report.summary.warnings)
        assertEquals(setOf("tema-acc"), report.analyses.keys)
    }
}
