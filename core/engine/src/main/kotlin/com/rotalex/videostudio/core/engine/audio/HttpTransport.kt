package com.rotalex.videostudio.core.engine.audio

import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * One HTTP POST to send: full URL, extra headers, raw body, and the
 * content type (sent as the `Content-Type` header by the transport).
 */
data class HttpRequestData(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray,
    val contentType: String,
)

/**
 * One HTTP response: status code plus raw body bytes.
 */
data class HttpResult(
    val status: Int,
    val body: ByteArray,
)

/**
 * POST-only HTTP boundary for audio providers. Tests inject a stub;
 * production uses [JdkHttpTransport].
 */
fun interface HttpTransport {
    fun post(request: HttpRequestData): HttpResult
}

/**
 * [HttpTransport] over the JDK `java.net.http.HttpClient` — no extra
 * dependency. The per-request timeout bounds the whole exchange.
 */
class JdkHttpTransport(private val timeoutSeconds: Long = 120) : HttpTransport {
    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(timeoutSeconds))
        .build()

    override fun post(request: HttpRequestData): HttpResult {
        val builder = HttpRequest.newBuilder()
            .uri(URI.create(request.url))
            .timeout(Duration.ofSeconds(timeoutSeconds))
            .header("Content-Type", request.contentType)
        for ((name, value) in request.headers) {
            builder.header(name, value)
        }
        val httpRequest = builder
            .POST(HttpRequest.BodyPublishers.ofByteArray(request.body))
            .build()
        val response = client.send(httpRequest, HttpResponse.BodyHandlers.ofByteArray())
        return HttpResult(status = response.statusCode(), body = response.body())
    }
}

internal fun endpointUrl(baseUrl: String, path: String): String {
    val base = baseUrl.trimEnd('/')
    return if (base.endsWith("/v1")) "$base/$path" else "$base/v1/$path"
}

internal fun httpFailure(providerId: String, operation: String, result: HttpResult): IllegalStateException {
    val detail = httpErrorMessage(result.body) ?: result.body.decodeToString().trim().take(200)
    return IllegalStateException("$providerId $operation failed (HTTP ${result.status}): $detail")
}

internal fun httpErrorMessage(body: ByteArray): String? {
    val root = try {
        Json.parseToJsonElement(body.decodeToString()) as? JsonObject
    } catch (error: SerializationException) {
        return null
    } ?: return null
    val error = root["error"] as? JsonObject
    val message = ((error?.get("message")) as? JsonPrimitive)?.contentOrNull
    return message?.ifEmpty { null } ?: ((root["error"] as? JsonPrimitive)?.contentOrNull)
}

internal object MultipartBodies {
    const val BOUNDARY = "----VideoStudioBoundary7MA4YWxkTrZu0gW"

    fun build(
        fields: List<Pair<String, String>>,
        fileField: String,
        filename: String,
        fileContentType: String,
        fileBytes: ByteArray,
        boundary: String = BOUNDARY,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        for ((name, value) in fields) {
            out.write(
                "--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n"
                    .encodeToByteArray(),
            )
        }
        out.write(
            (
                "--$boundary\r\n" +
                    "Content-Disposition: form-data; name=\"$fileField\"; filename=\"$filename\"\r\n" +
                    "Content-Type: $fileContentType\r\n\r\n"
                ).encodeToByteArray(),
        )
        out.write(fileBytes)
        out.write("\r\n--$boundary--\r\n".encodeToByteArray())
        return out.toByteArray()
    }
}
