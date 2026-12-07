package com.rotalex.videostudio.core.engine.audio

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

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
