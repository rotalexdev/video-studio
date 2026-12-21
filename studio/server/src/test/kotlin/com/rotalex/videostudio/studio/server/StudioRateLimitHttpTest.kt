package com.rotalex.videostudio.studio.server

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StudioRateLimitHttpTest {
    @TempDir
    lateinit var temp: Path

    private val services = mutableListOf<JobService>()

    @AfterEach
    fun stopJobs() {
        services.forEach { it.close() }
        services.clear()
    }

    private class QuickRunner : RenderRunner {
        val calls = CopyOnWriteArrayList<String>()

        override fun run(
            spec: RenderSpec,
            packageDir: Path,
            onProgress: (Double, String) -> Unit,
        ): List<String> {
            calls += spec.slug
            onProgress(0.5, "rendering")
            Files.createDirectories(packageDir)
            Files.writeString(packageDir.resolve("render.mp4"), "mp4")
            return listOf("render.mp4")
        }
    }

    private fun writeAssets() {
        Files.createDirectories(temp.resolve("web"))
        Files.writeString(temp.resolve("web/index.html"), "<html>shell</html>")
        Files.writeString(temp.resolve("web/webApp.js"), "bundle")
        Files.createDirectories(temp.resolve("scripts"))
        Files.writeString(temp.resolve("scripts/demo.yaml"), "style: test\n")
        Files.createDirectories(temp.resolve("audio"))
        Files.writeString(temp.resolve("audio/demo.wav"), "RIFF")
    }

    private fun ApplicationTestBuilder.studioApp(
        jobs: JobService? = null,
        token: String? = "secret",
        rateLimit: RateLimitConfig = RateLimitConfig(),
    ) {
        if (jobs != null) services += jobs
        application {
            registerStudioRoutes(
                store = ProjectStore(temp.resolve("projects")),
                authToken = token,
                assetsDir = temp.resolve("web"),
                jobs = jobs,
                workspaceRoot = temp,
                options = StudioRouteOptions(rateLimit = rateLimit),
            )
        }
    }

    private fun smallConfig(
        perIp: Int = 3,
        perToken: Int = 100,
        failedAuth: Int = 100,
        trustProxy: Boolean = false,
    ): RateLimitConfig =
        RateLimitConfig(
            perIpPerMinute = perIp,
            perTokenPerMinute = perToken,
            failedAuthPerMinute = failedAuth,
            trustProxy = trustProxy,
        )

    @Suppress("RedundantSuspendModifier") // exercises the suspend client API
    private suspend fun HttpClient.getProjects(token: String? = "secret"): Int =
        get("/api/projects") {
            if (token != null) header(STUDIO_TOKEN_HEADER, token)
        }.status.value

    @Test
    fun `exempt paths never return 429 after the api bucket is exhausted`() =
        testApplication {
            writeAssets()
            studioApp(rateLimit = smallConfig(perIp = 2))

            repeat(2) { assertEquals(200, client.getProjects()) }
            assertEquals(429, client.getProjects())

            assertEquals(HttpStatusCode.OK, client.get("/api/health").status)
            assertEquals(HttpStatusCode.OK, client.get("/").status)
            assertEquals(HttpStatusCode.OK, client.get("/assets/webApp.js").status)
            assertEquals(HttpStatusCode.OK, client.get("/webApp.js").status)
            assertEquals(HttpStatusCode.OK, client.get("/assets/i18n/en").status)
        }

    @Test
    fun `over per-ip limit answers 429 with retry-after and api error body`() =
        testApplication {
            writeAssets()
            studioApp(rateLimit = smallConfig(perIp = 2))

            assertEquals(200, client.getProjects())
            assertEquals(200, client.getProjects())
            val limited = client.get("/api/projects") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.TooManyRequests, limited.status)
            val retryAfter = limited.headers[HttpHeaders.RetryAfter]?.toLongOrNull()
            assertTrue(retryAfter != null && retryAfter in 1..60, "Retry-After: $retryAfter")
            assertEquals("""{"error":"rate limit exceeded"}""", limited.bodyAsText())
        }

    @Test
    fun `failed auth budget turns further bad tokens into 429`() =
        testApplication {
            writeAssets()
            studioApp(rateLimit = smallConfig(perIp = 100, failedAuth = 3))

            repeat(3) { index ->
                assertEquals(401, client.getProjects(token = "bad-$index"), "bad attempt $index")
            }
            assertEquals(429, client.getProjects(token = "bad-4"))
            assertEquals(429, client.getProjects(token = null))
            // A valid token is never blocked by the failed-auth bucket.
            assertEquals(200, client.getProjects(token = "secret"))
        }

    @Test
    fun `per-token bucket limits the same token across rotating ips`() =
        testApplication {
            writeAssets()
            studioApp(rateLimit = smallConfig(perIp = 100, perToken = 2, trustProxy = true))

            suspend fun HttpClient.getWithIp(ip: String) =
                get("/api/projects") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                    header("X-Forwarded-For", ip)
                }

            assertEquals(HttpStatusCode.OK, client.getWithIp("198.51.100.1").status)
            assertEquals(HttpStatusCode.OK, client.getWithIp("198.51.100.2").status)
            assertEquals(HttpStatusCode.TooManyRequests, client.getWithIp("198.51.100.3").status)

            val other =
                client.get("/api/projects") {
                    header(STUDIO_TOKEN_HEADER, "otro-token")
                    header("X-Forwarded-For", "198.51.100.9")
                }
            assertEquals(HttpStatusCode.Unauthorized, other.status)
        }

    @Test
    fun `forwarded for is ignored when proxy trust is off`() =
        testApplication {
            writeAssets()
            studioApp(rateLimit = smallConfig(perIp = 2, trustProxy = false))

            // Spoofed rotating IPs share the single remote-address bucket.
            repeat(2) { index ->
                val response =
                    client.get("/api/projects") {
                        header(STUDIO_TOKEN_HEADER, "secret")
                        header("X-Forwarded-For", "198.51.100.${index + 1}")
                    }
                assertEquals(HttpStatusCode.OK, response.status)
            }
            val third =
                client.get("/api/projects") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                    header("X-Forwarded-For", "198.51.100.3")
                }
            assertEquals(HttpStatusCode.TooManyRequests, third.status)
        }

    @Test
    fun `forwarded for is honored when proxy trust is on`() =
        testApplication {
            writeAssets()
            studioApp(rateLimit = smallConfig(perIp = 2, trustProxy = true))

            repeat(2) {
                val response =
                    client.get("/api/projects") {
                        header(STUDIO_TOKEN_HEADER, "secret")
                        header("X-Forwarded-For", "198.51.100.1")
                    }
                assertEquals(HttpStatusCode.OK, response.status)
            }
            val sameIp =
                client.get("/api/projects") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                    header("X-Forwarded-For", "198.51.100.1")
                }
            assertEquals(HttpStatusCode.TooManyRequests, sameIp.status)

            val otherIp =
                client.get("/api/projects") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                    header("X-Forwarded-For", "198.51.100.2")
                }
            assertEquals(HttpStatusCode.OK, otherIp.status)
        }

    @Test
    fun `malformed forwarded for falls back to remote address without 500`() =
        testApplication {
            writeAssets()
            studioApp(rateLimit = smallConfig(perIp = 2, trustProxy = true))

            val first =
                client.get("/api/projects") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                    header("X-Forwarded-For", "not-an-ip, also-bad")
                }
            assertEquals(HttpStatusCode.OK, first.status)
            val second =
                client.get("/api/projects") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                    header("X-Forwarded-For", " , ")
                }
            assertEquals(HttpStatusCode.OK, second.status)
        }

    @Test
    fun `garbage first forwarded entry buckets by remote address`() =
        testApplication {
            writeAssets()
            studioApp(rateLimit = smallConfig(perIp = 2, trustProxy = true))

            val garbage =
                client.get("/api/projects") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                    header("X-Forwarded-For", "garbage, 1.2.3.4")
                }
            assertEquals(HttpStatusCode.OK, garbage.status)
            assertEquals(200, client.getProjects())

            val third =
                client.get("/api/projects") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                    header("X-Forwarded-For", "garbage, 1.2.3.4")
                }
            assertEquals(HttpStatusCode.TooManyRequests, third.status)
            assertEquals(429, client.getProjects())
        }

    @Test
    fun `sse connect counts once and the stream is not cut`() =
        testApplication {
            writeAssets()
            val jobs = JobService(temp, QuickRunner(), pollMillis = 5)
            studioApp(jobs = jobs, rateLimit = smallConfig(perIp = 2))

            val id = client.postRender()
            val eventsBody = CompletableDeferred<String?>()
            val streamScope = CoroutineScope(EmptyCoroutineContext)
            val streamJob =
                streamScope.launch {
                    val body =
                        withTimeoutOrNull(15_000) {
                            client
                                .prepareGet("/api/jobs/$id/events") {
                                    header(STUDIO_TOKEN_HEADER, "secret")
                                }.execute { response ->
                                    response.bodyAsText()
                                }
                        }
                    eventsBody.complete(body)
                }
            val text = eventsBody.await()
            streamJob.cancel()
            streamScope.cancel()
            assertTrue(text != null && text.contains("event: job"), "sse body: $text")
            // perIp=2: submit consumed one slot and the connect the
            // second; the next API call is 429, proving the stream
            // counted exactly once at connect and never per event.
            assertEquals(429, client.getProjects())
            assertEquals(StudioJob.DONE, jobs.get(id)?.status)
        }

    @Suppress("RedundantSuspendModifier") // exercises the suspend client API
    private suspend fun HttpClient.postRender(): String {
        val response =
            post("/api/render") {
                header(STUDIO_TOKEN_HEADER, "secret")
                contentType(io.ktor.http.ContentType.Application.Json)
                setBody("""{"slug":"demo","script":"scripts/demo.yaml","narration":"audio/demo.wav"}""")
            }
        val body = response.bodyAsText()
        assertEquals(HttpStatusCode.Accepted, response.status, body)
        return extractId(body)
    }

    private fun extractId(body: String): String = body.substringAfter("\"id\":\"").substringBefore("\"")
}
