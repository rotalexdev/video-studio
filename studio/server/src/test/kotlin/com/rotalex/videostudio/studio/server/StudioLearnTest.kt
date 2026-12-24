package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.VideoRecipe
import com.rotalex.videostudio.core.engine.recipe.RecipeStore
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StudioLearnTest {
    @TempDir
    lateinit var temp: Path

    private fun ApplicationTestBuilder.learnApp(workspace: Path? = temp) {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                authToken = "secret",
                workspaceRoot = workspace,
                accountStore = workspace?.let { FileAccountStore(it) },
            )
        }
    }

    private fun writeRecipe(slug: String = "demo-folder") {
        val salidas = temp.resolve("fabrica-guiones").resolve("salidas")
        val pkg = salidas.resolve(slug)
        Files.createDirectories(pkg)
        val recipe =
            VideoRecipe(
                slug = slug,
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
    }

    private fun writeMetrics() {
        val metricsDir = temp.resolve("fabrica-guiones").resolve("metricas")
        Files.createDirectories(metricsDir)
        val csv =
            """
            fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente
            2026-01-01,demo-folder,tiktok,400,10,2,1,50,manual
            2026-01-02,demo-folder,tiktok,300,5,1,1,50,manual
            2026-01-03,demo-folder,tiktok,300,5,1,1,50,manual
            """.trimIndent()
        Files.writeString(metricsDir.resolve("metricas.csv"), csv)
    }

    @Test
    fun `learn report requires the session token`() {
        testApplication {
            learnApp()

            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/learn/report").status)
        }
    }

    @Test
    fun `learn report answers verdicts and proposals with applied false`() {
        testApplication {
            writeRecipe()
            writeMetrics()
            learnApp()

            val response = client.get("/api/learn/report") { header(STUDIO_TOKEN_HEADER, "secret") }

            assertEquals(HttpStatusCode.OK, response.status)
            val body = response.bodyAsText()
            assertTrue(body.contains("\"applied\":false"), body)
            assertTrue(body.contains("\"verdict\":\"promote\""), body)
            assertTrue(body.contains("Gancho ganador"), body)
            assertTrue(body.contains("riqueza_mental"), body)
        }
    }

    @Test
    fun `missing metrics answer 404 with the CLI guidance`() {
        testApplication {
            writeRecipe()
            learnApp()

            val response = client.get("/api/learn/report") { header(STUDIO_TOKEN_HEADER, "secret") }

            assertEquals(HttpStatusCode.NotFound, response.status)
            assertTrue(response.bodyAsText().contains("radar metrics --init"), "404 body")
        }
    }

    @Test
    fun `corrupt recipe store and malformed rules answer 500 naming the cause`() {
        testApplication {
            writeMetrics()
            val broken = temp.resolve("fabrica-guiones").resolve("salidas").resolve("broken")
            Files.createDirectories(broken)
            Files.writeString(broken.resolve("recipe.json"), "not json")
            learnApp()

            val corrupt = client.get("/api/learn/report") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.InternalServerError, corrupt.status)
            assertTrue(corrupt.bodyAsText().contains("recipe store is unreadable"), "corrupt body")

            Files.delete(broken.resolve("recipe.json"))
            Files.writeString(
                temp.resolve("fabrica-guiones").resolve("reglas-decision.json"),
                """{"sendsKill": 9.0, "sendsPromote": 5.0}""",
            )
            val malformed = client.get("/api/learn/report") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.InternalServerError, malformed.status)
            assertTrue(malformed.bodyAsText().contains("sendsKill"), "rules body")
        }
    }

    @Test
    fun `learn route stays unregistered without a workspace`() {
        testApplication {
            learnApp(workspace = null)

            val response = client.get("/api/learn/report") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.NotFound, response.status)
        }
    }
}
