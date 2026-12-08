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
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioJobsTest {

    @TempDir
    lateinit var temp: Path

    private val services = mutableListOf<JobService>()

    @AfterEach
    fun stopJobs() {
        services.forEach { it.close() }
        services.clear()
    }

    private class FakeRunner(
        private val behavior: (RenderSpec, Path) -> List<String>,
    ) : RenderRunner {
        override fun run(
            spec: RenderSpec,
            packageDir: Path,
            onProgress: (Double, String) -> Unit,
        ): List<String> {
            onProgress(0.5, "rendering")
            return behavior(spec, packageDir)
        }
    }

    private fun writeWorkspace() {
        Files.createDirectories(temp.resolve("scripts"))
        Files.writeString(temp.resolve("scripts/demo.yaml"), "style: test\n")
        Files.createDirectories(temp.resolve("audio"))
        Files.writeString(temp.resolve("audio/demo.wav"), "RIFF")
    }

    private fun ApplicationTestBuilder.studioApp(jobs: JobService, token: String? = null) {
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

    private fun renderBody(script: String = "scripts/demo.yaml", slug: String = "demo"): String =
        """{"slug":"$slug","script":"$script","narration":"audio/demo.wav"}"""

    private suspend fun HttpClient.createJob(body: String = renderBody()): String {
        val created = post("/api/render") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        val createdBody = created.bodyAsText()
        assertEquals(HttpStatusCode.Accepted, created.status, "create response: $createdBody")
        return Json.parseToJsonElement(createdBody).jsonObject.getValue("id").jsonPrimitive.content
    }

    private suspend fun HttpClient.awaitTerminal(id: String): String {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            val body = get("/api/jobs/$id").bodyAsText()
            val status = runCatching {
                Json.parseToJsonElement(body).jsonObject.getValue("status").jsonPrimitive.content
            }.getOrNull()
            if (status == StudioJob.DONE || status == StudioJob.FAILED) return body
            delay(25)
        }
        error("job $id did not reach a terminal state")
    }

    private fun successfulRunner(): FakeRunner = FakeRunner { _, packageDir ->
        Files.createDirectories(packageDir)
        Files.writeString(packageDir.resolve("render.mp4"), "mp4-bytes")
        Files.writeString(packageDir.resolve("render_report.json"), "{}")
        listOf("render.mp4", "render_report.json")
    }

    @Test
    fun `render job runs to completion and serves its artifacts`() = testApplication {
        writeWorkspace()
        studioApp(JobService(temp, successfulRunner(), pollMillis = 5))

        val id = client.createJob()
        val body = client.awaitTerminal(id)
        assertTrue(body.contains("\"status\":\"done\""), "job body: $body")
        assertTrue(body.contains("render.mp4"), "job body: $body")
        assertTrue(body.contains("render_report.json"), "job body: $body")

        val artifact = client.get("/api/jobs/$id/artifacts/render.mp4")
        assertEquals(HttpStatusCode.OK, artifact.status)
        assertEquals("mp4-bytes", artifact.bodyAsText())
    }

    @Test
    fun `job routes require the session token`() = testApplication {
        writeWorkspace()
        studioApp(JobService(temp, successfulRunner(), pollMillis = 5), token = "secret")

        val unauthorized = client.post("/api/render") {
            contentType(ContentType.Application.Json)
            setBody(renderBody())
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)

        val id = client.createJobWithToken()
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/jobs/$id").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/jobs/$id/events").status)
    }

    private suspend fun HttpClient.createJobWithToken(): String {
        val created = post("/api/render") {
            header(STUDIO_TOKEN_HEADER, "secret")
            contentType(ContentType.Application.Json)
            setBody(renderBody())
        }
        val createdBody = created.bodyAsText()
        assertEquals(HttpStatusCode.Accepted, created.status, "create response: $createdBody")
        return Json.parseToJsonElement(createdBody).jsonObject.getValue("id").jsonPrimitive.content
    }

    @Test
    fun `render rejects paths outside the workspace and missing files`() = testApplication {
        writeWorkspace()
        studioApp(JobService(temp, successfulRunner(), pollMillis = 5))

        val escaped = client.post("/api/render") {
            contentType(ContentType.Application.Json)
            setBody(renderBody(script = "../escape.yaml"))
        }
        val escapedBody = escaped.bodyAsText()
        assertEquals(HttpStatusCode.BadRequest, escaped.status, "escaped response: $escapedBody")
        assertTrue(escapedBody.contains("outside the workspace"), "escaped body: $escapedBody")

        val missing = client.post("/api/render") {
            contentType(ContentType.Application.Json)
            setBody(renderBody(script = "scripts/missing.yaml"))
        }
        val missingBody = missing.bodyAsText()
        assertEquals(HttpStatusCode.BadRequest, missing.status, "missing response: $missingBody")
        assertTrue(missingBody.contains("not found"), "missing body: $missingBody")

        val badSlug = client.post("/api/render") {
            contentType(ContentType.Application.Json)
            setBody(renderBody(slug = "Bad Slug"))
        }
        val badSlugBody = badSlug.bodyAsText()
        assertEquals(HttpStatusCode.BadRequest, badSlug.status, "slug response: $badSlugBody")
        assertTrue(badSlugBody.contains("invalid slug"), "slug body: $badSlugBody")
    }

    @Test
    fun `failed runner marks the job failed with the error`() = testApplication {
        writeWorkspace()
        studioApp(
            JobService(
                temp,
                FakeRunner { _, _ -> throw IllegalStateException("boom") },
                pollMillis = 5,
            ),
        )

        val id = client.createJob()
        val body = client.awaitTerminal(id)
        assertTrue(body.contains("\"status\":\"failed\""), "job body: $body")
        assertTrue(body.contains("boom"), "job body: $body")
    }

    @Test
    fun `unknown jobs answer json 404`() = testApplication {
        writeWorkspace()
        studioApp(JobService(temp, successfulRunner(), pollMillis = 5))

        val job = client.get("/api/jobs/job-missing")
        assertEquals(HttpStatusCode.NotFound, job.status)
        assertTrue(job.bodyAsText().contains("job not found"))

        val events = client.get("/api/jobs/job-missing/events")
        assertEquals(HttpStatusCode.NotFound, events.status)
        assertTrue(events.contentType()?.match(ContentType.Application.Json) == true)
    }

    @Test
    fun `events stream the job until it is done`() = testApplication {
        writeWorkspace()
        studioApp(JobService(temp, successfulRunner(), pollMillis = 5))

        val id = client.createJob()
        val events = client.get("/api/jobs/$id/events")
        assertEquals(HttpStatusCode.OK, events.status)
        val text = events.bodyAsText()
        assertTrue(text.contains("event: job"), "events body: $text")
        assertTrue(text.contains("\"status\":\"done\""), "events body: $text")
        assertTrue(text.contains("render.mp4"), "events body: $text")
    }

    @Test
    fun `artifact lookup rejects traversal outside the job package`() {
        writeWorkspace()
        val jobs = JobService(temp, successfulRunner(), pollMillis = 5)

        assertNull(jobs.artifact("job-missing", "../job.json"))
        assertNull(jobs.artifact("job-missing", "render.mp4"))
    }
}
