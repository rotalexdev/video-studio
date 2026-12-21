package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.core.domain.StudioProjectDraft
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class StudioApiClientTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    private fun clientReturning(
        status: HttpStatusCode,
        body: String,
        token: String? = "s3cret",
        captured: MutableList<HttpRequestData>? = null,
    ): StudioApiClient {
        val engine = MockEngine.create {
            addHandler { request ->
                captured?.add(request)
                respond(body, status, jsonHeaders)
            }
        }
        return StudioApiClient(
            baseUrl = "http://studio.test",
            tokenProvider = { token },
            client = HttpClient(engine),
        )
    }

    @Test
    fun healthReflectsStatus() = runBlocking {
        val ok = clientReturning(HttpStatusCode.OK, "{}")
        val down = clientReturning(HttpStatusCode.NotFound, "{}")

        assertTrue(ok.health())
        assertFalse(down.health())
    }

    @Test
    fun listProjectsParsesAndSendsToken() = runBlocking {
        val captured = mutableListOf<HttpRequestData>()
        val client = clientReturning(
            status = HttpStatusCode.OK,
            body = """[{"id":"demo","name":"Demo","account":"riqueza_mental","cues":[]}]""",
            captured = captured,
        )

        val projects = client.listProjects()

        assertEquals(listOf(StudioProject(id = "demo", name = "Demo", account = "riqueza_mental")), projects)
        assertEquals("s3cret", captured.single().headers["X-Studio-Token"])
    }

    @Test
    fun createProjectPostsTheDraft() = runBlocking {
        val captured = mutableListOf<HttpRequestData>()
        val client = clientReturning(
            status = HttpStatusCode.Created,
            body = """{"id":"demo","name":"Demo","account":"riqueza_mental","cues":[]}""",
            captured = captured,
        )

        val created = client.createProject(StudioProjectDraft(name = "Demo", account = "riqueza_mental"))

        val request = captured.single()
        assertEquals(HttpMethod.Post, request.method)
        val sentText = (request.body as? TextContent)?.text.orEmpty()
        assertTrue(sentText.contains("\"account\":\"riqueza_mental\""), "body: $sentText")
        assertEquals("demo", created.id)
    }

    @Test
    fun getProjectMaps404ToNullAndSaveUsesPut() = runBlocking {
        val missing = clientReturning(HttpStatusCode.NotFound, """{"error":"missing"}""")
        assertNull(missing.getProject("nope"))

        val captured = mutableListOf<HttpRequestData>()
        val saving = clientReturning(
            status = HttpStatusCode.OK,
            body = """{"id":"demo","name":"Demo 2","account":"riqueza_mental","cues":[]}""",
            captured = captured,
        )
        val saved = saving.saveProject(StudioProject(id = "demo", name = "Demo 2", account = "riqueza_mental"))
        assertEquals(HttpMethod.Put, captured.single().method)
        assertEquals("Demo 2", saved.name)
    }

    @Test
    fun deleteMaps204ToTrueAnd404ToFalse() = runBlocking {
        val deleted = clientReturning(HttpStatusCode.NoContent, "")
        val missing = clientReturning(HttpStatusCode.NotFound, """{"error":"missing"}""")

        assertTrue(deleted.deleteProject("demo"))
        assertFalse(missing.deleteProject("demo"))
    }

    @Test
    fun nonSuccessResponsesThrowWithStatusAndBody() = runBlocking {
        val client = clientReturning(HttpStatusCode.InternalServerError, """{"error":"boom"}""")

        val error = assertFailsWith<StudioApiException> { client.listProjects() }
        assertEquals(500, error.status)
        assertTrue(error.body.contains("boom"), "body: ${error.body}")
    }

    @Test
    fun themeTokensMaps200And404() = runBlocking {
        val tokens = com.rotalex.videostudio.core.domain.ThemeTokens(
            meta = com.rotalex.videostudio.core.domain.ThemeMeta(
                account = "riqueza_mental",
                seed = "#112233",
                variant = "neutral",
            ),
            light = mapOf("primary" to "#111111"),
            dark = mapOf("primary" to "#EEEEEE"),
        )
        val body = Json { encodeDefaults = true }.encodeToString(tokens)
        val found = clientReturning(HttpStatusCode.OK, body)
        val missing = clientReturning(HttpStatusCode.NotFound, """{"error":"unknown"}""")

        assertEquals(tokens, found.themeTokens("riqueza_mental"))
        assertNull(missing.themeTokens("nope"))
    }

    @Test
    fun listThemeAccountsParsesTheBundledList() = runBlocking {
        val client = clientReturning(
            HttpStatusCode.OK,
            """{"accounts":["estoico_diario","riqueza_mental"]}""",
        )

        assertEquals(listOf("estoico_diario", "riqueza_mental"), client.listThemeAccounts())
    }

    @Test
    fun listJobsSendsStatusAndLimitQuery() =
        runBlocking {
            val captured = mutableListOf<HttpRequestData>()
            val client =
                clientReturning(
                    status = HttpStatusCode.OK,
                    body =
                        """[{"id":"job-1","slug":"demo","status":"done","progress":1.0,""" +
                            """"message":"done","artifacts":["render.mp4"],"createdAt":42}]""",
                    captured = captured,
                )

            val jobs = client.listJobs(status = "done", limit = 5)

            assertEquals(1, jobs.size)
            assertEquals("job-1", jobs.single().id)
            assertEquals(42L, jobs.single().createdAt)
            val url = captured.single().url.toString()
            assertTrue(url.contains("status=done"), "url: $url")
            assertTrue(url.contains("limit=5"), "url: $url")
        }

    @Test
    fun cancelJobMaps200ToJobAnd404ToNull() =
        runBlocking {
            val jobBody = """{"id":"job-9","slug":"demo","status":"cancelled","message":"cancelled"}"""
            val found =
                clientReturning(HttpStatusCode.OK, jobBody).cancelJob("job-9")
            assertEquals("job-9", found?.id)
            assertEquals(StudioJobDto.STATUS_CANCELLED, found?.status)
            assertTrue(found?.terminal == true)

            val missing = clientReturning(HttpStatusCode.NotFound, """{"error":"job not found: job-9"}""")
            assertNull(missing.cancelJob("job-9"))
        }

    @Test
    fun queueFull503SurfacesAsException() =
        runBlocking {
            val client =
                clientReturning(
                    HttpStatusCode.ServiceUnavailable,
                    """{"error":"job queue full: 32 queued (max 32)"}""",
                )

            val error = assertFailsWith<StudioApiException> { client.cancelJob("job-1") }
            assertEquals(503, error.status)
            assertTrue(error.body.contains("job queue full"), "body: ${error.body}")
        }

    @Test
    fun listAccountsParsesBundledAccounts() = runBlocking {
        val account = Account(
            id = "demo",
            label = "Demo",
            seed = "#112233",
            variant = "neutral",
            voiceId = "em_alex",
        )
        val body = Json { encodeDefaults = true }.encodeToString(
            ListSerializer(Account.serializer()),
            listOf(account),
        )
        val client = clientReturning(HttpStatusCode.OK, body)

        assertEquals(listOf(account), client.listAccounts())
    }
}
