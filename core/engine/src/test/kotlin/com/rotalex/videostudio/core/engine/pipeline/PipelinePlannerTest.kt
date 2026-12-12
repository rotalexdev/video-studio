package com.rotalex.videostudio.core.engine.pipeline

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class PipelinePlannerTest {
    @TempDir
    lateinit var temp: Path

    private val planner = PipelinePlanner()

    @Test
    fun `default plan is pre-render plus daily in legacy order`() {
        val steps = planner.plan(listOf("pre-render", "daily"))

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
            steps.map { it.tool },
        )
        assertEquals("pre-render", steps.first().stage)
        assertEquals("daily", steps.last().stage)
    }

    @Test
    fun `weekly plan has the nine legacy steps`() {
        val steps = planner.plan(listOf("weekly"))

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
            steps.map { it.tool },
        )
    }

    @Test
    fun `stage selection is canonicalized regardless of input order`() {
        val steps = planner.plan(listOf("weekly", "pre-render"))

        assertEquals(15, steps.size)
        assertEquals("filtro_palabras", steps.first().tool)
        assertEquals("handles", steps.last().tool)
    }

    @Test
    fun `all expands to the three stages`() {
        val report = planner.buildReport(listOf("all"), accounts = 3, dryRun = true)

        assertEquals(listOf("pre-render", "daily", "weekly"), report.stages)
        assertEquals(22, report.steps.size)
        assertEquals(3, report.accounts)
        assertTrue(report.dryRun)
    }

    @Test
    fun `unknown stage is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            planner.plan(listOf("bogus"))
        }
    }

    @Test
    fun `availability marks every ported tool`() {
        val steps = planner.plan(listOf("pre-render", "daily", "weekly"))
        val byTool = steps.associateBy { it.tool }

        assertTrue(byTool.getValue("filtro_palabras").available)
        assertTrue(byTool.getValue("biblia_estilo").available)
        assertTrue(byTool.getValue("doctor").available)
        assertTrue(byTool.getValue("tablero").available)
        assertTrue(byTool.getValue("tanda_status").available)
        assertTrue(byTool.getValue("anticolision").available)
        assertTrue(byTool.getValue("calendario").available)
        assertTrue(byTool.getValue("radar_temas").available)
        assertEquals(22, steps.size)
        assertEquals(22, steps.count { it.available })

        val filtro = byTool.getValue("filtro_palabras")
        assertEquals("T13", filtro.task)
        assertEquals("word filter", filtro.label)
        val tanda = byTool.getValue("tanda_status")
        assertEquals("", tanda.task)
        assertEquals("package status", tanda.label)
    }

    @Test
    fun `legacy account counting reads cuentas ids and ignores missing files`() {
        val payload = temp.resolve("payload")
        Files.createDirectories(payload)
        Files.writeString(
            payload.resolve("cuentas.yml"),
            """
            cuentas:
              - id: demo
              - id: otra
            """.trimIndent(),
        )

        assertEquals(2, PipelinePlanner.countLegacyAccounts(payload))
        assertEquals(0, PipelinePlanner.countLegacyAccounts(temp.resolve("missing")))
    }
}
