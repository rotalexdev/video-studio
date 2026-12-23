package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.PipelineRunReport
import com.rotalex.videostudio.core.domain.PipelineStepOutcome
import com.rotalex.videostudio.core.domain.RadarTopicIdea
import com.rotalex.videostudio.core.domain.RadarTopicsReport
import com.rotalex.videostudio.core.domain.StyleBible
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StudioPipelineRadarTest {
    @TempDir
    lateinit var temp: Path

    private fun ApplicationTestBuilder.pipelineApp(
        workspace: Path? = temp,
        token: String? = "secret",
        options: StudioRouteOptions = StudioRouteOptions(),
    ) {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                authToken = token,
                workspaceRoot = workspace,
                accountStore = workspace?.let { FileAccountStore(it) },
                options = options,
            )
        }
    }

    @Suppress("RedundantSuspendModifier") // exercises the suspend client API
    private suspend fun HttpClient.postJson(
        path: String,
        body: String,
        token: String? = "secret",
    ) = post(path) {
        if (token != null) header(STUDIO_TOKEN_HEADER, token)
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    @Suppress("RedundantSuspendModifier") // exercises the suspend client API
    private suspend fun HttpClient.getAuthed(
        path: String,
        token: String? = "secret",
    ) = get(path) {
        if (token != null) header(STUDIO_TOKEN_HEADER, token)
    }

    private val testJson = Json { encodeDefaults = true }

    private fun minimalYaml(
        cuenta: String = "riqueza_mental",
        tema: String = "Atención",
        voice: String = "Carga cognitiva: lo que procesa tu cabeza hoy.",
    ): String =
        """
        estilo: concept-drop
        cuenta: $cuenta
        duracion: 30
        tema: $tema
        beats:
          - id: definicion
            rol: definicion
            t_in: 0
            t_out: 3
            on_screen: narrative/definition-card
            voz: "$voice"
            broll_cue: archive
        """.trimIndent()

    private fun writeGuion() {
        val guiones = temp.resolve("fabrica-guiones").resolve("guiones")
        Files.createDirectories(guiones)
        Files.writeString(guiones.resolve("guion-demo_riqueza_mental.yaml"), minimalYaml())
    }

    private fun writePipelineReport() {
        val reportes = temp.resolve("fabrica-guiones").resolve("reportes")
        Files.createDirectories(reportes)
        val report =
            PipelineRunReport(
                stages = listOf("daily"),
                steps =
                    listOf(
                        PipelineStepOutcome(
                            stage = "daily",
                            tool = "tablero",
                            label = "board",
                            status = "PASSED",
                            detail = "ok",
                            durationMs = 5,
                        ),
                    ),
                failures = 0,
            )
        Files.writeString(reportes.resolve("pipeline.json"), testJson.encodeToString(report) + "\n")
    }

    private fun writeMetrics(rows: List<String>) {
        val dir = temp.resolve("fabrica-guiones").resolve("metricas")
        Files.createDirectories(dir)
        val header = "fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente"
        Files.writeString(dir.resolve("metricas.csv"), (listOf(header) + rows).joinToString("\n") + "\n")
    }

    private fun writeTopicsSnapshot(
        date: String,
        body: String,
    ) {
        val dir = temp.resolve("fabrica-guiones").resolve("radar")
        Files.createDirectories(dir)
        Files.writeString(dir.resolve("${date}_resultados.json"), body)
    }

    private fun treeSnapshot(root: Path): Map<String, Long> {
        if (!Files.exists(root)) return emptyMap()
        return Files.walk(root).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .sorted()
                .toList()
                .associate { root.relativize(it).toString() to Files.size(it) }
        }
    }

    @Test
    fun `every pipeline and radar route requires the session token`() {
        testApplication {
            pipelineApp()
            val planBody = testJson.encodeToString(PipelinePlanRequest("daily"))

            assertEquals(
                HttpStatusCode.Unauthorized,
                client.postJson("/api/pipeline/plan", planBody, token = null).status,
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.getAuthed("/api/pipeline/report", token = null).status,
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.getAuthed("/api/radar/route", token = null).status,
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.getAuthed("/api/radar/metrics", token = null).status,
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.getAuthed("/api/radar/topics", token = null).status,
            )
        }
    }

    @Test
    fun `plan answers every stage selection and rejects unknown stages`() {
        testApplication {
            pipelineApp()
            val expectations =
                mapOf(
                    "pipeline" to "\"stages\":[\"pre-render\",\"daily\"]",
                    "pre-render" to "\"stages\":[\"pre-render\"]",
                    "daily" to "\"stages\":[\"daily\"]",
                    "weekly" to "\"stages\":[\"weekly\"]",
                    "all" to "\"stages\":[\"pre-render\",\"daily\",\"weekly\"]",
                )
            for ((stage, fragment) in expectations) {
                val response =
                    client.postJson(
                        "/api/pipeline/plan",
                        testJson.encodeToString(PipelinePlanRequest(stage)),
                    )
                assertEquals(HttpStatusCode.OK, response.status, "stage $stage")
                val body = response.bodyAsText()
                assertTrue(body.contains(fragment), "stage $stage: $body")
                assertTrue(body.contains("\"accounts\":0"), "zero accounts: $body")
            }

            val unknown =
                client.postJson(
                    "/api/pipeline/plan",
                    testJson.encodeToString(PipelinePlanRequest("monthly")),
                )
            assertEquals(HttpStatusCode.BadRequest, unknown.status)
            assertTrue(unknown.bodyAsText().contains("monthly"), "unknown stage body")
        }
    }

    @Test
    fun `plan counts accounts from the store`() {
        testApplication {
            val bundle =
                AccountBundle(
                    account =
                        Account(
                            id = "cuenta1",
                            label = "Cuenta 1",
                            seed = "#112233",
                            variant = "v",
                            voiceId = "voz",
                        ),
                    bible = StyleBible(account = "cuenta1", name = "Cuenta 1"),
                )
            FileAccountStore(temp).create(bundle)
            pipelineApp()

            val response =
                client.postJson(
                    "/api/pipeline/plan",
                    testJson.encodeToString(PipelinePlanRequest("daily")),
                )

            assertEquals(HttpStatusCode.OK, response.status)
            assertTrue(response.bodyAsText().contains("\"accounts\":1"), "accounts count")
        }
    }

    @Test
    fun `stored pipeline report present absent corrupt and oversized`() {
        testApplication {
            pipelineApp()

            val absent = client.getAuthed("/api/pipeline/report")
            assertEquals(HttpStatusCode.NotFound, absent.status)
            assertTrue(
                absent.bodyAsText().contains("run the pipeline from the CLI"),
                "absent guidance",
            )

            writePipelineReport()
            val present = client.getAuthed("/api/pipeline/report")
            assertEquals(HttpStatusCode.OK, present.status)
            val presentBody = present.bodyAsText()
            assertTrue(presentBody.contains("\"tool\":\"tablero\""), presentBody)
            assertTrue(presentBody.contains("\"failures\":0"), presentBody)

            val reportes = temp.resolve("fabrica-guiones").resolve("reportes")
            Files.writeString(reportes.resolve("pipeline.json"), "not json")
            val corrupt = client.getAuthed("/api/pipeline/report")
            assertEquals(HttpStatusCode.InternalServerError, corrupt.status)
            assertTrue(corrupt.bodyAsText().contains("pipeline report is corrupt"), "corrupt body")

            Files.writeString(reportes.resolve("pipeline.json"), "x".repeat(5_300_000))
            val oversized = client.getAuthed("/api/pipeline/report")
            assertEquals(HttpStatusCode.InternalServerError, oversized.status)
            assertTrue(oversized.bodyAsText().contains("pipeline report is too large"), "oversized body")
        }
    }

    @Test
    fun `radar route carries snapshot findings and validates thresholds`() {
        testApplication {
            pipelineApp()

            val missing = client.getAuthed("/api/radar/route")
            assertEquals(HttpStatusCode.OK, missing.status)
            assertTrue(missing.bodyAsText().contains("E1-sin-radar"), "missing snapshot finding")

            writeGuion()
            writeTopicsSnapshot(
                "2026-12-01",
                """{"date":"2026-12-01","searches":1,"ideas":""" +
                    """[{"titulo":"Idea uno","snippet":"s","host":"example.com"}]}""",
            )
            val routed = client.getAuthed("/api/radar/route")
            assertEquals(HttpStatusCode.OK, routed.status)
            val routedBody = routed.bodyAsText()
            assertTrue(routedBody.contains("2026-12-01_resultados.json"), routedBody)
            assertTrue(routedBody.contains("\"poolCount\":1"), routedBody)

            assertEquals(
                HttpStatusCode.BadRequest,
                client.getAuthed("/api/radar/route?epThreshold=abc").status,
            )
            assertEquals(
                HttpStatusCode.BadRequest,
                client.getAuthed("/api/radar/route?epThreshold=2").status,
            )
            assertEquals(
                HttpStatusCode.BadRequest,
                client.getAuthed("/api/radar/route?refThreshold=-1").status,
            )
        }
    }

    @Test
    fun `radar metrics present missing and empty`() {
        testApplication {
            pipelineApp()

            val missing = client.getAuthed("/api/radar/metrics")
            assertEquals(HttpStatusCode.NotFound, missing.status)
            assertTrue(missing.bodyAsText().contains("--init"), "missing guidance")

            writeMetrics(emptyList())
            val empty = client.getAuthed("/api/radar/metrics")
            assertEquals(HttpStatusCode.NotFound, empty.status)
            assertTrue(empty.bodyAsText().contains("no loaded rows"), "empty guidance")

            writeMetrics(
                listOf(
                    "2026-11-18,myth-tear-feroz,tiktok,12400,980,64,122,61.0,demo",
                    "2026-11-18,story-turn-diario,tiktok,8200,890,71,96,72.0,demo",
                ),
            )
            val present = client.getAuthed("/api/radar/metrics")
            assertEquals(HttpStatusCode.OK, present.status)
            assertTrue(present.bodyAsText().contains("\"rows\":2"), "metrics rows")
        }
    }

    @Test
    fun `radar topics latest snapshot present absent and corrupt`() {
        testApplication {
            pipelineApp()

            val absent = client.getAuthed("/api/radar/topics")
            assertEquals(HttpStatusCode.NotFound, absent.status)
            assertTrue(absent.bodyAsText().contains("radar topics"), "absent guidance")

            val report =
                RadarTopicsReport(
                    date = "2026-12-01",
                    searches = 3,
                    ideas = listOf(RadarTopicIdea(title = "Idea uno", host = "example.com", score = 7)),
                )
            writeTopicsSnapshot("2026-12-01", testJson.encodeToString(report))
            val present = client.getAuthed("/api/radar/topics")
            assertEquals(HttpStatusCode.OK, present.status)
            val presentBody = present.bodyAsText()
            assertTrue(presentBody.contains("\"date\":\"2026-12-01\""), presentBody)
            assertTrue(presentBody.contains("Idea uno"), presentBody)

            writeTopicsSnapshot("2026-12-02", "not json")
            val corrupt = client.getAuthed("/api/radar/topics")
            assertEquals(HttpStatusCode.InternalServerError, corrupt.status)
            assertTrue(corrupt.bodyAsText().contains("radar snapshot is unreadable"), "corrupt body")
        }
    }

    @Test
    fun `pipeline and radar endpoints write no files`() {
        testApplication {
            writeGuion()
            writePipelineReport()
            writeMetrics(listOf("2026-11-18,myth-tear-feroz,tiktok,12400,980,64,122,61.0,demo"))
            val report = RadarTopicsReport(date = "2026-12-01", searches = 1, ideas = emptyList())
            writeTopicsSnapshot("2026-12-01", testJson.encodeToString(report))
            pipelineApp()
            val before = treeSnapshot(temp)

            assertEquals(
                HttpStatusCode.OK,
                client
                    .postJson(
                        "/api/pipeline/plan",
                        testJson.encodeToString(PipelinePlanRequest("all")),
                    ).status,
            )
            assertEquals(HttpStatusCode.OK, client.getAuthed("/api/pipeline/report").status)
            assertEquals(HttpStatusCode.OK, client.getAuthed("/api/radar/route").status)
            assertEquals(HttpStatusCode.OK, client.getAuthed("/api/radar/metrics").status)
            assertEquals(HttpStatusCode.OK, client.getAuthed("/api/radar/topics").status)
            assertEquals(before, treeSnapshot(temp), "read endpoints must not write files")
        }
    }

    @Test
    fun `pipeline and radar routes stay unregistered without a workspace`() {
        testApplication {
            pipelineApp(workspace = null)

            val plan =
                client.postJson(
                    "/api/pipeline/plan",
                    testJson.encodeToString(PipelinePlanRequest("daily")),
                )
            assertEquals(HttpStatusCode.NotFound, plan.status)
            assertEquals(HttpStatusCode.NotFound, client.getAuthed("/api/radar/topics").status)
            assertEquals(HttpStatusCode.NotFound, client.getAuthed("/api/pipeline/report").status)
        }
    }

    @Test
    fun `rate limit applies to pipeline routes`() {
        testApplication {
            pipelineApp(
                options =
                    StudioRouteOptions(
                        rateLimit =
                            RateLimitConfig(
                                perIpPerMinute = 2,
                                perTokenPerMinute = 100,
                                failedAuthPerMinute = 100,
                            ),
                    ),
            )
            val body = testJson.encodeToString(PipelinePlanRequest("daily"))
            assertEquals(HttpStatusCode.OK, client.postJson("/api/pipeline/plan", body).status)
            assertEquals(HttpStatusCode.OK, client.postJson("/api/pipeline/plan", body).status)
            assertEquals(
                HttpStatusCode.TooManyRequests,
                client.postJson("/api/pipeline/plan", body).status,
            )
        }
    }
}
