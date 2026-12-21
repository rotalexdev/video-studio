package com.rotalex.videostudio.studio.server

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
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StudioJobsListCancelTest {
    @TempDir
    lateinit var temp: Path

    private val services = mutableListOf<JobService>()

    @AfterEach
    fun stopJobs() {
        services.forEach { it.close() }
        services.clear()
    }

    private class BlockingRunner : RenderRunner {
        val started = CopyOnWriteArrayList<String>()
        val release = CountDownLatch(1)

        override fun run(
            spec: RenderSpec,
            packageDir: Path,
            onProgress: (Double, String) -> Unit,
        ): List<String> {
            started += spec.slug
            onProgress(0.1, "working")
            release.await(30, TimeUnit.SECONDS)
            Files.createDirectories(packageDir)
            Files.writeString(packageDir.resolve("render.mp4"), "mp4")
            return listOf("render.mp4")
        }
    }

    private class QuickRunner : RenderRunner {
        override fun run(
            spec: RenderSpec,
            packageDir: Path,
            onProgress: (Double, String) -> Unit,
        ): List<String> {
            onProgress(0.5, "rendering")
            Files.createDirectories(packageDir)
            Files.writeString(packageDir.resolve("render.mp4"), "mp4")
            return listOf("render.mp4")
        }
    }

    private fun writeWorkspace() {
        Files.createDirectories(temp.resolve("scripts"))
        Files.writeString(temp.resolve("scripts/demo.yaml"), "style: test\n")
        Files.createDirectories(temp.resolve("audio"))
        Files.writeString(temp.resolve("audio/demo.wav"), "RIFF")
    }

    private fun ApplicationTestBuilder.studioApp(
        jobs: JobService,
        token: String? = null,
    ) {
        services += jobs
        application {
            registerStudioRoutes(
                store = ProjectStore(temp.resolve("projects")),
                authToken = token,
                jobs = jobs,
                workspaceRoot = temp,
            )
        }
    }

    private fun renderBody(slug: String): String =
        """{"slug":"$slug","script":"scripts/demo.yaml",""" +
            """"narration":"audio/demo.wav"}"""

    @Suppress("RedundantSuspendModifier") // exercises the suspend client API
    private suspend fun HttpClient.createJob(
        slug: String,
        token: String? = null,
    ): String {
        val created =
            post("/api/render") {
                contentType(ContentType.Application.Json)
                if (token != null) header(STUDIO_TOKEN_HEADER, token)
                setBody(renderBody(slug))
            }
        val body = created.bodyAsText()
        assertEquals(HttpStatusCode.Accepted, created.status, "create $slug: $body")
        return Json
            .parseToJsonElement(body)
            .jsonObject
            .getValue("id")
            .jsonPrimitive.content
    }

    @Suppress("RedundantSuspendModifier") // polls suspend client calls
    private suspend fun HttpClient.awaitStatus(
        id: String,
        status: String,
    ): String {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            val body = get("/api/jobs/$id").bodyAsText()
            val found =
                runCatching {
                    Json
                        .parseToJsonElement(body)
                        .jsonObject
                        .getValue("status")
                        .jsonPrimitive.content
                }.getOrNull()
            if (found == status) return body
            delay(25)
        }
        error("job $id did not reach $status")
    }

    private fun idsIn(body: String): List<String> =
        Json.parseToJsonElement(body).jsonArray.map { element ->
            element.jsonObject
                .getValue("id")
                .jsonPrimitive.content
        }

    @Test
    fun `list returns jobs newest first and skips unreadable files`() =
        testApplication {
            writeWorkspace()
            val jobs = JobService(temp, BlockingRunner(), pollMillis = 5)
            studioApp(jobs)

            val first = client.createJob("first")
            val second = client.createJob("second")
            val corruptDir = temp.resolve("jobs/job-corrupt1")
            Files.createDirectories(corruptDir)
            Files.writeString(corruptDir.resolve("job.json"), "not json")

            val response = client.get("/api/jobs")
            assertEquals(HttpStatusCode.OK, response.status)
            val ids = idsIn(response.bodyAsText())
            assertTrue(second in ids && first in ids, "ids: $ids")
            assertEquals(listOf(second, first), ids.take(2), "newest first expected: $ids")
            assertTrue("job-corrupt1" !in ids, "corrupt job must be skipped: $ids")

            val single = client.get("/api/jobs/job-corrupt1")
            assertEquals(HttpStatusCode.InternalServerError, single.status)
        }

    @Test
    fun `list filters by status and validates query params`() =
        testApplication {
            writeWorkspace()
            studioApp(JobService(temp, QuickRunner(), pollMillis = 5))

            val doneId = client.createJob("done-one")
            client.awaitStatus(doneId, StudioJob.DONE)

            val filtered = client.get("/api/jobs?status=done")
            assertEquals(HttpStatusCode.OK, filtered.status)
            assertEquals(listOf(doneId), idsIn(filtered.bodyAsText()))

            val noneRunning = client.get("/api/jobs?status=running")
            assertEquals(HttpStatusCode.OK, noneRunning.status)
            assertEquals(emptyList(), idsIn(noneRunning.bodyAsText()))

            assertEquals(HttpStatusCode.BadRequest, client.get("/api/jobs?status=bogus").status)
            assertEquals(HttpStatusCode.BadRequest, client.get("/api/jobs?limit=0").status)
            assertEquals(HttpStatusCode.BadRequest, client.get("/api/jobs?limit=501").status)
            assertEquals(HttpStatusCode.BadRequest, client.get("/api/jobs?limit=abc").status)

            val one = client.get("/api/jobs?limit=1")
            assertEquals(HttpStatusCode.OK, one.status)
            assertEquals(1, idsIn(one.bodyAsText()).size)
        }

    @Test
    fun `list applies limit after sorting newest first`() =
        testApplication {
            writeWorkspace()
            studioApp(JobService(temp, QuickRunner(), pollMillis = 5))
            val a = client.createJob("aaa")
            client.awaitStatus(a, StudioJob.DONE)
            val b = client.createJob("bbb")
            client.awaitStatus(b, StudioJob.DONE)
            val c = client.createJob("ccc")
            client.awaitStatus(c, StudioJob.DONE)

            val response = client.get("/api/jobs?limit=2")
            assertEquals(listOf(c, b), idsIn(response.bodyAsText()))
        }

    @Test
    fun `legacy job without createdAt lists without crashing`() =
        testApplication {
            writeWorkspace()
            val dir = temp.resolve("jobs/job-legacy1")
            Files.createDirectories(dir)
            Files.writeString(
                dir.resolve("job.json"),
                """{"id":"job-legacy1","slug":"legacy","status":"done","progress":1.0,""" +
                    """"message":"done","artifacts":["render.mp4"]}""" + "\n",
            )
            studioApp(JobService(temp, QuickRunner(), pollMillis = 5))

            val response = client.get("/api/jobs")
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(listOf("job-legacy1"), idsIn(response.bodyAsText()))
        }

    @Test
    fun `cancel queued job never invokes the runner`() =
        testApplication {
            writeWorkspace()
            val runner = BlockingRunner()
            val jobs = JobService(temp, runner, pollMillis = 5, concurrency = 1)
            studioApp(jobs)

            val running = client.createJob("runner-one")
            val queued = client.createJob("queued-two")
            val deadline = System.currentTimeMillis() + 15_000
            while (runner.started.isEmpty() && System.currentTimeMillis() < deadline) delay(25)
            assertEquals(listOf("runner-one"), runner.started.toList())

            val cancelled = client.post("/api/jobs/$queued/cancel")
            assertEquals(HttpStatusCode.OK, cancelled.status)
            val cancelledBody = cancelled.bodyAsText()
            assertTrue(cancelledBody.contains("\"status\":\"cancelled\""), cancelledBody)
            assertTrue(cancelledBody.contains("\"id\":\"$queued\""), cancelledBody)

            val again = client.post("/api/jobs/$queued/cancel")
            assertEquals(HttpStatusCode.OK, again.status)

            runner.release.countDown()
            client.awaitStatus(running, StudioJob.DONE)
            delay(200)
            // The worker dequeued the cancelled job and skipped it.
            assertEquals(listOf("runner-one"), runner.started.toList())
            val persisted = jobs.get(queued)
            assertEquals(StudioJob.CANCELLED, persisted?.status)
        }

    @Test
    fun `cancel terminal is idempotent and unknown or malformed ids fail`() =
        testApplication {
            writeWorkspace()
            val jobs = JobService(temp, QuickRunner(), pollMillis = 5)
            studioApp(jobs)

            val id = client.createJob("done-job")
            val doneBody = client.awaitStatus(id, StudioJob.DONE)
            val cancelled = client.post("/api/jobs/$id/cancel")
            assertEquals(HttpStatusCode.OK, cancelled.status)
            assertEquals(doneBody, cancelled.bodyAsText())

            assertEquals(HttpStatusCode.NotFound, client.post("/api/jobs/job-unknown1/cancel").status)
            assertEquals(HttpStatusCode.BadRequest, client.post("/api/jobs/BAD_ID/cancel").status)
        }

    @Test
    fun `list and cancel routes require the session token`() =
        testApplication {
            writeWorkspace()
            studioApp(JobService(temp, QuickRunner(), pollMillis = 5), token = "secret")

            val id = client.createJob("token-job", token = "secret")
            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/jobs").status)
            assertEquals(HttpStatusCode.Unauthorized, client.post("/api/jobs/$id/cancel").status)

            val ok = client.get("/api/jobs") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.OK, ok.status)
        }

    @Test
    fun `queue full rejects with 503 and retry-after without persisting`() =
        testApplication {
            writeWorkspace()
            val runner = BlockingRunner()
            val jobs = JobService(temp, runner, pollMillis = 5, concurrency = 1, maxQueuedJobs = 2)
            studioApp(jobs)

            client.createJob("one")
            client.createJob("two")
            client.createJob("three")
            val deadline = System.currentTimeMillis() + 15_000
            while (runner.started.isEmpty() && System.currentTimeMillis() < deadline) delay(25)
            assertEquals(1, runner.started.size)

            val before =
                Files.list(temp.resolve("jobs")).use { stream -> stream.count() }
            val rejected =
                client.post("/api/render") {
                    contentType(ContentType.Application.Json)
                    setBody(renderBody("four"))
                }
            val rejectedBody = rejected.bodyAsText()
            assertEquals(HttpStatusCode.ServiceUnavailable, rejected.status, rejectedBody)
            assertEquals("30", rejected.headers["Retry-After"])
            assertTrue(rejectedBody.contains("job queue full"), rejectedBody)
            val after =
                Files.list(temp.resolve("jobs")).use { stream -> stream.count() }
            assertEquals(before, after, "rejected job must not be persisted")

            // After releasing, a queued job completes and admission opens again.
            runner.release.countDown()
            delay(300)
            val admitted =
                client.post("/api/render") {
                    contentType(ContentType.Application.Json)
                    setBody(renderBody("five"))
                }
            assertEquals(HttpStatusCode.Accepted, admitted.status, admitted.bodyAsText())
        }

    @Test
    fun `queue full message names queued and max counts`() =
        testApplication {
            writeWorkspace()
            val runner = BlockingRunner()
            val jobs = JobService(temp, runner, pollMillis = 5, concurrency = 1, maxQueuedJobs = 1)
            studioApp(jobs)
            client.createJob("one")
            client.createJob("two")

            val rejected =
                client.post("/api/render") {
                    contentType(ContentType.Application.Json)
                    setBody(renderBody("three"))
                }
            val body = rejected.bodyAsText()
            assertEquals(HttpStatusCode.ServiceUnavailable, rejected.status, body)
            assertTrue(body.contains("job queue full: 1 queued (max 1)"), body)
            assertEquals("30", rejected.headers["Retry-After"])
        }
}
