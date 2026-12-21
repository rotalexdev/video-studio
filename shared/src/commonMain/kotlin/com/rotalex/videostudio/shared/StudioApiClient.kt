package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.core.domain.StudioProjectDraft
import com.rotalex.videostudio.core.domain.ThemeTokens
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** The session token header every protected API route requires. */
const val STUDIO_TOKEN_HEADER: String = "X-Studio-Token"

/** A non-success studio API response, carrying status and body. */
class StudioApiException(
    val status: Int,
    val body: String,
) : Exception("studio api $status: $body")

/**
 * Typed client for the studio Ktor API, shared by every CMP
 * client. The `HttpClient` engine is platform-provided (CIO on
 * JVM/desktop, JS/Wasm engines on the web, MockEngine in tests);
 * the token comes from [tokenProvider] per request.
 */
class StudioApiClient(
    private val baseUrl: String,
    private val tokenProvider: () -> String? = { null },
    private val client: HttpClient,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
) {
    suspend fun health(): Boolean = try {
        client.get(url("/api/health")) { authenticate() }.status.isSuccess()
    } catch (_: Exception) {
        false
    }

    suspend fun listProjects(): List<StudioProject> {
        val body = client.get(url("/api/projects")) { authenticate() }.successText()
        return json.decodeFromString(ListSerializer(StudioProject.serializer()), body)
    }

    suspend fun getProject(id: String): StudioProject? {
        val response = client.get(url("/api/projects/$id")) { authenticate() }
        if (response.status == HttpStatusCode.NotFound) return null
        return json.decodeFromString(StudioProject.serializer(), response.successText())
    }

    suspend fun createProject(draft: StudioProjectDraft): StudioProject {
        val response = client.post(url("/api/projects")) {
            authenticate()
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(draft))
        }
        return json.decodeFromString(StudioProject.serializer(), response.successText())
    }

    suspend fun saveProject(project: StudioProject): StudioProject {
        val response = client.put(url("/api/projects/${project.id}")) {
            authenticate()
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(project))
        }
        return json.decodeFromString(StudioProject.serializer(), response.successText())
    }

    suspend fun deleteProject(id: String): Boolean {
        val response = client.delete(url("/api/projects/$id")) { authenticate() }
        return when (response.status) {
            HttpStatusCode.NoContent -> true
            HttpStatusCode.NotFound -> false
            else -> throw StudioApiException(response.status.value, response.bodyAsText())
        }
    }

    suspend fun listAccounts(): List<Account> {
        val body = client.get(url("/api/accounts")) { authenticate() }.successText()
        return json.decodeFromString(ListSerializer(Account.serializer()), body)
    }

    /** The bundled M3 token pack for [account]; null when unknown (404). */
    suspend fun themeTokens(account: String): ThemeTokens? {
        val response = client.get(url("/api/theme/$account")) { authenticate() }
        if (response.status == HttpStatusCode.NotFound) return null
        return json.decodeFromString(ThemeTokens.serializer(), response.successText())
    }

    /**
     * Lists render jobs (newest first), optionally filtered by
     * one exact status (`queued|running|done|failed|cancelled`)
     * and truncated to [limit] (server range 1..500).
     */
    suspend fun listJobs(
        status: String? = null,
        limit: Int? = null,
    ): List<StudioJobDto> {
        val query = mutableListOf<String>()
        if (status != null) query += "status=$status"
        if (limit != null) query += "limit=$limit"
        val suffix = if (query.isEmpty()) "" else "?" + query.joinToString("&")
        val body = client.get(url("/api/jobs$suffix")) { authenticate() }.successText()
        return json.decodeFromString(ListSerializer(StudioJobDto.serializer()), body)
    }

    /**
     * Cancels one render job and returns its resulting state;
     * null when the server answers 404 (unknown job). Any other
     * non-2xx (for example the queue-full `503` shape on other
     * calls) surfaces as [StudioApiException], never swallowed.
     */
    suspend fun cancelJob(id: String): StudioJobDto? {
        val response = client.post(url("/api/jobs/$id/cancel")) { authenticate() }
        if (response.status == HttpStatusCode.NotFound) return null
        return json.decodeFromString(StudioJobDto.serializer(), response.successText())
    }

    /** Bundled theme account ids offered by `GET /api/theme`. */
    suspend fun listThemeAccounts(): List<String> {
        val body = client.get(url("/api/theme")) { authenticate() }.successText()
        val accounts = json.parseToJsonElement(body).jsonObject["accounts"] as? JsonArray
        return accounts?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
    }

    private fun url(path: String): String = baseUrl.trimEnd('/') + path

    private fun io.ktor.client.request.HttpRequestBuilder.authenticate() {
        tokenProvider()?.let { header(STUDIO_TOKEN_HEADER, it) }
    }

    private suspend fun HttpResponse.successText(): String {
        val body = bodyAsText()
        if (!status.isSuccess()) {
            throw StudioApiException(status.value, body)
        }
        return body
    }
}
