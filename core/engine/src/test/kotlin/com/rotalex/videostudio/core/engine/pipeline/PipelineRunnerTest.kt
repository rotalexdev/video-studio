package com.rotalex.videostudio.core.engine.pipeline

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PipelineRunnerTest {
    private var tick = 0L

    private fun clock(): () -> Long =
        {
            tick += 10
            tick
        }

    private fun passing(vararg tools: String): Map<String, PipelineStepExecutor> =
        tools.associateWith { PipelineStepExecutor { StepVerdict(true, "ok $it") } }

    @Test
    fun `executes steps in canonical stage order with durations`() {
        var now = 100L
        val runner =
            PipelineRunner(
                executors = passing("pacing", "doctor", "tablero"),
                clock = {
                    now += 5
                    now
                },
            )

        val report = runner.run(listOf("daily", "pre-render"))

        assertEquals(listOf("pre-render", "daily"), report.stages)
        assertEquals(
            listOf(
                "filtro_palabras",
                "biblia_estilo",
                "anticolision",
                "boveda",
                "series_plan",
                "pacing",
                "calendario",
                "qa_audio",
                "retencion",
                "doctor",
                "render_gestor",
                "tablero",
                "tanda_status",
            ),
            report.steps.map { it.tool },
        )
        // pacing/doctor/tablero executed; the rest have no executor.
        assertEquals("PASSED", report.steps.single { it.tool == "pacing" }.status)
        assertEquals(10, report.steps.count { it.status == "SKIPPED" })
        assertEquals(0, report.failures)
        assertEquals(5L, report.steps.single { it.tool == "pacing" }.durationMs)
    }

    @Test
    fun `strict stops at the first failure and skips the rest`() {
        val executors =
            passing("filtro_palabras", "pacing", "doctor") +
                mapOf(
                    "biblia_estilo" to PipelineStepExecutor { StepVerdict(false, "drift") },
                )
        val runner = PipelineRunner(executors, clock())

        val report = runner.run(listOf("pre-render", "daily"), strict = true)

        assertEquals(1, report.failures)
        val byTool = report.steps.associateBy { it.tool }
        assertEquals("PASSED", byTool.getValue("filtro_palabras").status)
        assertEquals("FAILED", byTool.getValue("biblia_estilo").status)
        assertEquals("SKIPPED", byTool.getValue("anticolision").status)
        assertTrue(byTool.getValue("anticolision").detail.contains("strict"))
        assertEquals("SKIPPED", byTool.getValue("pacing").status)
    }

    @Test
    fun `non-strict continues past failures`() {
        val executors =
            passing("pacing") +
                mapOf(
                    "filtro_palabras" to PipelineStepExecutor { StepVerdict(false, "blocking term") },
                )
        val runner = PipelineRunner(executors, clock())

        val report = runner.run(listOf("pre-render"))

        assertEquals(1, report.failures)
        assertEquals("PASSED", report.steps.single { it.tool == "pacing" }.status)
    }

    @Test
    fun `resume skips tools that passed in the previous run`() {
        val runner = PipelineRunner(passing("filtro_palabras", "pacing"), clock())

        val report =
            runner.run(
                listOf("pre-render"),
                resumePassedTools = setOf("filtro_palabras"),
            )

        val filtro = report.steps.single { it.tool == "filtro_palabras" }
        assertEquals("SKIPPED", filtro.status)
        assertTrue(filtro.detail.contains("resumed"), filtro.detail)
        assertEquals("PASSED", report.steps.single { it.tool == "pacing" }.status)
    }

    @Test
    fun `executor exceptions become failed steps instead of aborting`() {
        val executors =
            mapOf<String, PipelineStepExecutor>(
                "filtro_palabras" to PipelineStepExecutor { throw IllegalStateException("boom") },
                "pacing" to PipelineStepExecutor { StepVerdict(true) },
            )
        val runner = PipelineRunner(executors, clock())

        val report = runner.run(listOf("pre-render"))

        val filtro = report.steps.single { it.tool == "filtro_palabras" }
        assertEquals("FAILED", filtro.status)
        assertTrue(filtro.detail.contains("boom"), filtro.detail)
        assertEquals("PASSED", report.steps.single { it.tool == "pacing" }.status)
    }

    @Test
    fun `hook fires before and after each step with index and total`() {
        val events = mutableListOf<PipelineStepEvent>()
        val tools = listOf("filtro_palabras", "biblia_estilo", "anticolision", "boveda", "series_plan", "pacing")
        val runner = PipelineRunner(passing(*tools.toTypedArray()), clock())

        runner.run(listOf("pre-render")) { events += it }

        assertEquals(12, events.size)
        val befores = events.filter { it.outcome == null }
        val afters = events.filter { it.outcome != null }
        assertEquals(listOf(0, 1, 2, 3, 4, 5), befores.map { it.index })
        assertEquals(tools, befores.map { it.tool })
        assertTrue(befores.all { it.total == 6 && it.stage == "pre-render" })
        assertEquals(listOf(0, 1, 2, 3, 4, 5), afters.map { it.index })
        assertTrue(afters.all { it.outcome?.status == "PASSED" })
    }

    @Test
    fun `hook throwing before a step cancels the run before that step executes`() {
        val executed = mutableListOf<String>()
        val tools = listOf("filtro_palabras", "biblia_estilo", "anticolision", "boveda", "series_plan", "pacing")
        val executors =
            tools.associateWith { tool ->
                PipelineStepExecutor {
                    executed += tool
                    StepVerdict(true)
                }
            }
        val runner = PipelineRunner(executors, clock())

        assertFailsWith<IllegalStateException> {
            runner.run(listOf("pre-render")) { event ->
                if (event.outcome == null && event.index == 1) check(false) { "cancelled" }
            }
        }
        assertEquals(listOf("filtro_palabras"), executed)
    }

    @Test
    fun `weekly stage runs the network tools through their executors`() {
        val runner =
            PipelineRunner(
                passing(
                    "radar_temas",
                    "verifica_datos",
                    "enrutador",
                    "optimizador",
                    "dub_planner",
                    "fatiga_formato",
                    "campanas",
                    "fuentes_vivas",
                    "handles",
                ),
                clock(),
            )

        val report = runner.run(listOf("weekly"))

        assertEquals(9, report.steps.size)
        assertEquals(0, report.failures)
        assertEquals(
            listOf(
                "radar_temas",
                "verifica_datos",
                "enrutador",
                "optimizador",
                "dub_planner",
                "fatiga_formato",
                "campanas",
                "fuentes_vivas",
                "handles",
            ),
            report.steps.map { it.tool },
        )
    }
}
