package com.rotalex.videostudio.core.engine.livesources

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Outcome of one HTTP probe, mirroring the legacy urllib split
 * between responses, HTTP errors and network failures.
 */
sealed class FetchOutcome {
    data class Responded(
        val code: Int,
        val finalUrl: String,
        val body: String = "",
    ) : FetchOutcome()

    data class HttpError(val code: Int) : FetchOutcome()

    data class NetworkError(val message: String) : FetchOutcome()
}

/** HTTP probe boundary for the live-source and handle checkers. */
fun interface HttpFetcher {
    fun fetch(url: String, timeoutSeconds: Int): FetchOutcome
}

/**
 * Production fetcher on the JDK HttpClient: browser UA, redirects
 * followed, optional `Range: bytes=0-1023` light GET (some sites
 * reject HEAD), body capped at [maxBodyChars] characters.
 */
class JdkHttpFetcher(
    private val ranged: Boolean = false,
    private val maxBodyChars: Int = 200_000,
) : HttpFetcher {
    private val client = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    override fun fetch(url: String, timeoutSeconds: Int): FetchOutcome {
        val builder = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(timeoutSeconds.toLong()))
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "es-AR,es")
            .GET()
        if (ranged) {
            builder.header("Range", "bytes=0-1023")
        }
        return try {
            val response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() >= 400) {
                FetchOutcome.HttpError(response.statusCode())
            } else {
                FetchOutcome.Responded(
                    code = response.statusCode(),
                    finalUrl = response.uri().toString(),
                    body = response.body().take(maxBodyChars),
                )
            }
        } catch (error: Exception) {
            FetchOutcome.NetworkError((error.message ?: error.toString()).take(120))
        }
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    }
}
