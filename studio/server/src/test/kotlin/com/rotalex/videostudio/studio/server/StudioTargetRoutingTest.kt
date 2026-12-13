package com.rotalex.videostudio.studio.server

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioTargetRoutingTest {

    @TempDir
    lateinit var temp: Path

    private val services = mutableListOf<JobService>()

    @AfterEach
    fun stopServices() {
        services.forEach { it.close() }
        services.clear()
    }

    private fun recordingRunner(): RenderRunner = mockk<RenderRunner>().also { runner ->
        every { runner.run(any(), any(), any()) } answers {
            val packageDir = secondArg<Path>()
            Files.createDirectories(packageDir)
            Files.writeString(packageDir.resolve("render.mp4"), "fake")
            listOf("render.mp4")
        }
    }

    private fun assertRanOnce(runner: RenderRunner) {
        verify(exactly = 1) { runner.run(any(), any(), any()) }
    }

    private fun assertNeverRan(runner: RenderRunner) {
        verify(exactly = 0) { runner.run(any(), any(), any()) }
    }

    private fun writeInputs() {
        Files.createDirectories(temp.resolve("scripts"))
        Files.writeString(temp.resolve("scripts/demo.yaml"), "style: test\n")
        Files.createDirectories(temp.resolve("audio"))
        Files.writeString(temp.resolve("audio/demo.wav"), "RIFF")
    }

    private fun app(local: RenderRunner, remote: RenderRunner?) = JobService(
        workspaceRoot = temp,
        runner = local,
        pollMillis = 5,
        remoteRunner = remote,
    ).also { services += it }

    private suspend fun awaitStatus(jobs: JobService, id: String, status: String): StudioJob? =
        withTimeoutOrNull(15_000) {
            var current: StudioJob? = null
            while (current == null || current.status != status) {
                current = jobs.get(id)
                if (current?.status != status) delay(25)
            }
            current!!
        }

    @Test
    fun colabTargetRunsThroughRemoteRunner() = testApplication {
        writeInputs()
        val local = recordingRunner()
        val remote = recordingRunner()
        val jobs = app(local, remote)
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")), jobs = jobs, workspaceRoot = temp)
        }

        val response = client.post("/api/render") {
            contentType(ContentType.Application.Json)
            setBody(
                """{"slug":"demo","script":"scripts/demo.yaml","narration":"audio/demo.wav","target":"colab"}""",
            )
        }
        assertEquals(HttpStatusCode.Accepted, response.status, "body: ${response.bodyAsText()}")
        val jobId = Regex(""""id":"([^"]+)"""").find(response.bodyAsText())?.groupValues?.get(1)

        val done = awaitStatus(jobs, jobId!!, StudioJob.DONE)
        assertEquals(StudioJob.DONE, done?.status)
        assertEquals("colab", done?.target)
        assertRanOnce(remote)
        assertNeverRan(local)
    }

    @Test
    fun localTargetStaysOnLocalRunner() = testApplication {
        writeInputs()
        val local = recordingRunner()
        val remote = recordingRunner()
        val jobs = app(local, remote)
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")), jobs = jobs, workspaceRoot = temp)
        }

        val response = client.post("/api/render") {
            contentType(ContentType.Application.Json)
            setBody("""{"slug":"demo","script":"scripts/demo.yaml","narration":"audio/demo.wav"}""")
        }
        assertEquals(HttpStatusCode.Accepted, response.status)
        val jobId = Regex(""""id":"([^"]+)"""").find(response.bodyAsText())?.groupValues?.get(1)

        val done = awaitStatus(jobs, jobId!!, StudioJob.DONE)
        assertEquals("local", done?.target)
        assertRanOnce(local)
        assertNeverRan(remote)
    }

    @Test
    fun unconfiguredColabFailsTheJobExplicitly() = testApplication {
        writeInputs()
        val local = recordingRunner()
        val jobs = app(local, remote = null)
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")), jobs = jobs, workspaceRoot = temp)
        }

        val response = client.post("/api/render") {
            contentType(ContentType.Application.Json)
            setBody(
                """{"slug":"demo","script":"scripts/demo.yaml","narration":"audio/demo.wav","target":"colab"}""",
            )
        }
        assertEquals(HttpStatusCode.Accepted, response.status)
        val jobId = Regex(""""id":"([^"]+)"""").find(response.bodyAsText())?.groupValues?.get(1)

        val failed = awaitStatus(jobs, jobId!!, StudioJob.FAILED)
        assertTrue(failed?.error.orEmpty().contains("colab"), "error: ${failed?.error}")
        assertNeverRan(local)
    }

    @Test
    fun unknownTargetIsRejected() = testApplication {
        writeInputs()
        val jobs = app(recordingRunner(), recordingRunner())
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")), jobs = jobs, workspaceRoot = temp)
        }

        val response = client.post("/api/render") {
            contentType(ContentType.Application.Json)
            setBody(
                """{"slug":"demo","script":"scripts/demo.yaml","narration":"audio/demo.wav","target":"moon"}""",
            )
        }
        assertEquals(HttpStatusCode.BadRequest, response.status)
    }

    @Test
    fun resolveValidatesTargets() {
        writeInputs()
        val spec = RenderRequests.resolve(
            temp,
            RenderRequest(
                slug = "demo",
                script = "scripts/demo.yaml",
                narration = "audio/demo.wav",
                target = "colab",
            ),
        )
        assertEquals("colab", spec.target)
        assertEquals("local", RenderRequests.resolve(
            temp,
            RenderRequest(slug = "demo", script = "scripts/demo.yaml", narration = "audio/demo.wav"),
        ).target)
    }
}
