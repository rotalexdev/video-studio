package com.rotalex.videostudio.studio.server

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
import java.util.concurrent.CopyOnWriteArrayList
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

    private class RecordingRunner(private val label: String) : RenderRunner {
        val slugs = CopyOnWriteArrayList<String>()

        override fun run(
            spec: RenderSpec,
            packageDir: Path,
            onProgress: (Double, String) -> Unit,
        ): List<String> {
            slugs += label
            Files.createDirectories(packageDir)
            Files.writeString(packageDir.resolve("render.mp4"), "fake")
            return listOf("render.mp4")
        }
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
        val local = RecordingRunner("local")
        val remote = RecordingRunner("remote")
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
        assertEquals(listOf("remote"), remote.slugs.toList())
        assertEquals(emptyList(), local.slugs.toList())
    }

    @Test
    fun localTargetStaysOnLocalRunner() = testApplication {
        writeInputs()
        val local = RecordingRunner("local")
        val remote = RecordingRunner("remote")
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
        assertEquals(listOf("local"), local.slugs.toList())
        assertEquals(emptyList(), remote.slugs.toList())
    }

    @Test
    fun unconfiguredColabFailsTheJobExplicitly() = testApplication {
        writeInputs()
        val local = RecordingRunner("local")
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
        assertEquals(emptyList(), local.slugs.toList())
    }

    @Test
    fun unknownTargetIsRejected() = testApplication {
        writeInputs()
        val jobs = app(RecordingRunner("local"), RecordingRunner("remote"))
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
