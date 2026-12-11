package com.rotalex.videostudio.core.engine.manual

import com.rotalex.videostudio.core.domain.ManualTool
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ManualGeneratorTest {

    private val generator = ManualGenerator()

    private fun tool(
        name: String,
        tid: String = "",
        summary: String = "Does a thing.",
        flags: List<String> = listOf("--gate"),
        hasGate: Boolean = true,
    ) = ManualTool(name = name, tid = tid, title = name, summary = summary, flags = flags, hasGate = hasGate)

    @Test
    fun `tools without gate or summary fail M1 and M2`() {
        val findings = generator.evaluate(
            listOf(
                tool("sin-gate", summary = "Algo.", flags = emptyList(), hasGate = false),
                tool("sin-resumen", summary = " "),
                tool("ok-tool"),
            ),
        )

        assertEquals(listOf("M1-sin-gate", "M2-sin-docstring"), findings.map { it.rule })
        assertTrue(findings.all { it.severity == "FAIL" })
        assertTrue(findings[0].detail.contains("sin-gate"), findings[0].detail)
    }

    @Test
    fun `exempt infrastructure commands and their groups pass without gate`() {
        val findings = generator.evaluate(
            listOf(
                tool("version", flags = emptyList(), hasGate = false),
                tool("remote colab run", flags = emptyList(), hasGate = false),
                tool("job list", flags = emptyList(), hasGate = false),
                tool("pipeline daily", flags = emptyList(), hasGate = false),
            ),
        )
        assertTrue(findings.isEmpty(), findings.toString())
    }

    @Test
    fun `sort order puts capability ids first then blank-id by name`() {
        val sorted = generator.sortTools(
            listOf(
                tool("zeta"),
                tool("pacing", tid = "T39"),
                tool("board", tid = "T22"),
                tool("alpha"),
            ),
        )
        assertEquals(listOf("board", "pacing", "alpha", "zeta"), sorted.map { it.name })
    }

    @Test
    fun `report counts gates and failures`() {
        val report = generator.report(
            listOf(
                tool("board", tid = "T22"),
                tool("version", flags = emptyList(), hasGate = false),
                tool("roto", summary = "", flags = emptyList(), hasGate = false),
            ),
        )
        assertEquals(3, report.summary.tools)
        assertEquals(1, report.summary.withGate)
        assertEquals(2, report.summary.fails)
        assertEquals(0, report.summary.warnings)
        assertEquals(3, report.tools.size)
    }

    @Test
    fun `manual renders protocol pipeline cron and tool sections`() {
        val text = generator.buildManual(
            tools = listOf(
                tool("board", tid = "T22", flags = listOf("--gate", "--json", "--legacy")),
                tool("version", flags = emptyList(), hasGate = false),
            ),
            pipelineSteps = listOf(
                ManualPipelineStep(stage = "pre-render", tool = "pacing", label = "retention risk"),
                ManualPipelineStep(stage = "daily", tool = "board", label = "matrix board"),
                ManualPipelineStep(stage = "weekly", tool = "optimize", label = "suggestions"),
            ),
            generatedOn = "2026-12-11",
        )

        assertTrue(text.contains("# Operations manual — video-studio"), text)
        assertTrue(text.contains("auto-generated 2026-12-11"), text)
        assertTrue(text.contains("video-studio board --gate"), text)
        assertTrue(text.contains("PRE-RENDER (before producing)"), text)
        assertTrue(text.contains("- `pacing` — retention risk"), text)
        assertTrue(text.contains("DAILY (day summary)"), text)
        assertTrue(text.contains("WEEKLY (network, by hand)"), text)
        assertTrue(text.contains("30 7 * * * video-studio pipeline daily"), text)
        assertTrue(text.contains("### board (T22)"), text)
        assertTrue(text.contains("video-studio board --gate"), text)
        assertTrue(text.contains("flags: --json --legacy"), text)
        assertTrue(text.contains("### version"), text)
    }
}
