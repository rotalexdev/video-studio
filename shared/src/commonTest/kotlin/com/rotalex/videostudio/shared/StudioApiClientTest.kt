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
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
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
        token: String? = "s3cret",
        captured: MutableList<HttpRequestData>? = null,
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(HttpRequestData) -> io.ktor.client.engine.HttpResponseData,
    ): StudioApiClient {
        val engine = MockEngine.create {
            addHandler { request ->
                captured?.add(request)
                handler(request)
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
        val ok = clientReturning { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        val down = clientReturning { respond("{}", HttpStatusCode.NotFound, jsonHeaders) }

        assertTrue(ok.health())
        assertFalse(down.health())
    }

    @Test
    fun listProjectsParsesAndSendsToken() = runBlocking {
        val captured = mutableListOf<HttpRequestData>()
        val client = clientReturning(
            handler = {
                respond(
                    """[{"id":"demo","name":"Demo","account":"riqueza_mental","cues":[]}]""",
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
            },
            captured = captured,
        )

        val projects = client.listProjects()

        assertEquals(listOf(StudioProject(id = "demo", name = "Demo", account = "riqueza_mental")), projects)
        assertEquals("s3cret", captured.single().headers["X-Studio-Token"])
    }

    @Test
    fun createProjectPostsTheDraft() = runBlocking {
        var seenMethod: HttpMethod? = null
        var seenBody: String? = null
        val client = clientReturning(
            handler = { request ->
                seenMethod = request.method
                seenBody = request.body.toString()
                respond(
                    """{"id":"demo","name":"Demo","account":"riqueza_mental","cues":[]}""",
                    HttpStatusCode.Created,
                    jsonHeaders,
                )
            },
        )

        val created = client.createProject(StudioProjectDraft(name = "Demo", account = "riqueza_mental"))

        assertEquals(HttpMethod.Post, seenMethod)
        assertTrue(seenBody.orEmpty().contains("\"account\":\"riqueza_mental\""), "body: $seenBody")
        assertEquals("demo", created.id)
    }

    @Test
    fun getProjectMaps404ToNullAndSaveUsesPut() = runBlocking {
        val missing = clientReturning { respond("""{"error":"missing"}""", HttpStatusCode.NotFound, jsonHeaders) }
        assertNull(missing.getProject("nope"))

        var seenMethod: HttpMethod? = null
        val saving = clientReturning(
            handler = { request ->
                seenMethod = request.method
                respond(
                    """{"id":"demo","name":"Demo 2","account":"riqueza_mental","cues":[]}""",
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
            },
        )
        val saved = saving.saveProject(StudioProject(id = "demo", name = "Demo 2", account = "riqueza_mental"))
        assertEquals(HttpMethod.Put, seenMethod)
        assertEquals("Demo 2", saved.name)
    }

    @Test
    fun deleteMaps204ToTrueAnd404ToFalse() = runBlocking {
        val deleted = clientReturning { respond("", HttpStatusCode.NoContent) }
        val missing = clientReturning { respond("""{"error":"missing"}""", HttpStatusCode.NotFound, jsonHeaders) }

        assertTrue(deleted.deleteProject("demo"))
        assertFalse(missing.deleteProject("demo"))
    }

    @Test
    fun nonSuccessResponsesThrowWithStatusAndBody() = runBlocking {
        val client = clientReturning { respond("""{"error":"boom"}""", HttpStatusCode.InternalServerError, jsonHeaders) }

        val error = assertFailsWith<StudioApiException> { client.listProjects() }
        assertEquals(500, error.status)
        assertTrue(error.body.contains("boom"), "body: ${error.body}")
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
            kotlinx.serialization.builtins.ListSerializer(Account.serializer()),
            listOf(account),
        )
        val client = clientReturning { respond(body, HttpStatusCode.OK, jsonHeaders) }

        assertEquals(listOf(account), client.listAccounts())
    }
}
