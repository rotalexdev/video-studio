package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.testing.test
import com.rotalex.videostudio.core.domain.VideoRecipe
import com.rotalex.videostudio.core.engine.recipe.RecipeStore
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LearnCommandsTest {
    @TempDir
    lateinit var temp: Path

    private fun writeWorkspace(
        retentionPct: Int = 50,
        withMetrics: Boolean = true,
    ) {
        val fabrica = temp.resolve("fabrica-guiones")
        val salidas = fabrica.resolve("salidas")
        val pkg = salidas.resolve("demo-folder")
        Files.createDirectories(pkg)
        val recipe =
            VideoRecipe(
                slug = "demo-folder",
                account = "riqueza_mental",
                style = "concept-drop",
                topic = "Atención",
                hookText = "Gancho ganador",
                durationS = 30.0,
                voiceId = "voz-1",
                engineVersion = "dev",
                createdAt = 1L,
            )
        RecipeStore(salidas).save(recipe, pkg)
        if (withMetrics) {
            val metricsDir = fabrica.resolve("metricas")
            Files.createDirectories(metricsDir)
            val csv =
                """
                fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente
                2026-01-01,demo-folder,tiktok,400,10,2,1,$retentionPct,manual
                2026-01-02,demo-folder,tiktok,300,5,1,1,$retentionPct,manual
                2026-01-03,demo-folder,tiktok,300,5,1,1,$retentionPct,manual
                """.trimIndent()
            Files.writeString(metricsDir.resolve("metricas.csv"), csv)
        }
    }

    @Test
    fun `evaluate writes hook proposals for human review and applies nothing`() {
        writeWorkspace()
        val result = LearnEvaluateCommand({ temp }).test("")

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("proposals: 1"), result.stdout)
        assertTrue(result.stdout.contains("applied: false"), result.stdout)
        val proposals = temp.resolve("fabrica-guiones").resolve("propuestas-hooks.json")
        assertTrue(Files.isRegularFile(proposals), "propuestas-hooks.json must exist")
        val body = Files.readString(proposals)
        assertTrue(body.contains("Gancho ganador"), body)
        assertTrue(body.contains("riqueza_mental"), body)
    }

    @Test
    fun `evaluate json reports the full loop with applied false`() {
        writeWorkspace()
        val result = LearnEvaluateCommand({ temp }).test("--json")

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("\"applied\": false"), result.stdout)
        assertTrue(result.stdout.contains("\"verdict\": \"promote\""), result.stdout)
        assertTrue(result.stdout.contains("Gancho ganador"), result.stdout)
    }

    @Test
    fun `evaluate gate exits 1 when no proposal survives the rules`() {
        writeWorkspace(retentionPct = 40)
        val result = LearnEvaluateCommand({ temp }).test("--gate")

        assertEquals(1, result.statusCode)
        assertTrue(result.stdout.contains("proposals: 0"), result.stdout)
    }

    @Test
    fun `missing metrics exit 5 with the radar guidance`() {
        writeWorkspace(withMetrics = false)
        val result = LearnEvaluateCommand({ temp }).test("")

        assertEquals(5, result.statusCode)
        assertTrue(result.stdout.contains("radar metrics --init"), result.stdout)
    }

    @Test
    fun `malformed decision rules exit 5 naming the offending field`() {
        writeWorkspace()
        Files.writeString(
            temp.resolve("fabrica-guiones").resolve("reglas-decision.json"),
            """{"sendsKill": 9.0, "sendsPromote": 5.0}""",
        )
        val result = LearnEvaluateCommand({ temp }).test("")

        assertEquals(5, result.statusCode)
        assertTrue(result.stdout.contains("sendsKill"), result.stdout)
    }
}
