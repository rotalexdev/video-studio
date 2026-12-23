package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.PipelineRunReport
import com.rotalex.videostudio.core.domain.PipelineStepOutcome
import com.rotalex.videostudio.core.domain.StyleBible
import com.rotalex.videostudio.core.engine.pipeline.PipelinePlanner
import com.rotalex.videostudio.core.engine.pipeline.PipelineStepExecutor
import com.rotalex.videostudio.core.engine.pipeline.PipelineStepWiring
import com.rotalex.videostudio.core.engine.pipeline.StepVerdict
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudioPipelineJobTest {
    @TempDir
    lateinit var temp: Path

    private val services = mutableListOf<JobService>()

    @AfterEach
    fun stopServices() {
        services.forEach { it.close() }
        services.clear()
    }

    private val testJson = Json { encodeDefaults = true }

    private class QuickRenderRunner : RenderRunner {
        val started = CopyOnWriteArrayList<String>()

        override fun run(
            spec: RenderSpec,
            packageDir: Path,
            onProgress: (Double, String) -> Unit,
        ): List<String> {
            started += spec.slug
            onProgress(0.5, "working")
            Files.createDirectories(packageDir)
            return listOf("render.mp4")
        }
    }

    private fun fakeExecutors(
        calls: MutableList<String>,
        verdicts: Map<String, StepVerdict> = emptyMap(),
        gateTool: String? = null,
        gate: CountDownLatch? = null,
        started: CountDownLatch? = null,
    ): () -> Map<String, PipelineStepExecutor> =
        {
            PipelinePlanner()
                .plan(listOf("pre-render", "daily", "weekly"))
                .map { it.tool }
                .distinct()
                .associateWith { tool ->
                    PipelineStepExecutor {
                        calls += tool
                        if (tool == gateTool) {
                            started?.countDown()
                            gate?.await(30, TimeUnit.SECONDS)
                        }
                        verdicts[tool] ?: StepVerdict(true, "ok $tool")
                    }
                }
        }

    private fun pipelineJobs(
        executors: () -> Map<String, PipelineStepExecutor>,
        renderRunner: RenderRunner = QuickRenderRunner(),
        maxQueuedJobs: Int = DEFAULT_MAX_QUEUED_JOBS,
    ): JobService {
        val jobs =
            JobService(
                temp,
                renderRunner,
                pollMillis = 5,
                concurrency = 1,
                maxQueuedJobs = maxQueuedJobs,
                pipelineExecutors = executors,
                pipelineAccountStore = FileAccountStore(temp),
            )
        services += jobs
        return jobs
    }

    @Suppress("RedundantSuspendModifier") // polls with a suspend timeout helper
    private suspend fun awaitStatus(
        jobs: JobService,
        id: String,
        status: String,
    ): StudioJob? =
        withTimeoutOrNull(15_000) {
            var current = jobs.get(id)
            while (current == null || current.status != status) {
                current = jobs.get(id)
                if (current?.status != status) delay(25)
            }
            current
        }

    private fun createAccount() {
        FileAccountStore(temp).create(
            AccountBundle(
                account =
                    Account(
                        id = "cuenta1",
                        label = "Cuenta 1",
                        seed = "#112233",
                        variant = "v",
                        voiceId = "voz",
                    ),
                bible = StyleBible(account = "cuenta1", name = "Cuenta 1"),
            ),
        )
    }

    private fun dailySteps(): List<String> = PipelinePlanner().plan(listOf("daily")).map { it.tool }

    @Suppress("RedundantSuspendModifier") // exercises the suspend client API
    private suspend fun HttpClient.postJson(
        path: String,
        body: String,
        token: String? = "secret",
    ) = post(path) {
        if (token != null) header(STUDIO_TOKEN_HEADER, token)
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private fun extractId(body: String): String = body.substringAfter("\"id\":\"").substringBefore("\"")

    @Test
    fun `submit runs to done writing the report and copying the artifact`() {
        val calls = CopyOnWriteArrayList<String>()
        testApplication {
            createAccount()
            val jobs = pipelineJobs(fakeExecutors(calls))
            application {
                registerStudioRoutes(
                    ProjectStore(temp.resolve("projects")),
                    authToken = "secret",
                    jobs = jobs,
                    workspaceRoot = temp,
                    accountStore = FileAccountStore(temp),
                )
            }

            val response =
                client.postJson(
                    "/api/pipeline/run",
                    testJson.encodeToString(PipelineRunRequest(listOf("daily"))),
                )
            assertEquals(HttpStatusCode.Accepted, response.status)
            val body = response.bodyAsText()
            assertTrue(body.contains("\"kind\":\"pipeline\""), body)
            val id = extractId(body)

            val done = awaitStatus(jobs, id, StudioJob.DONE)
            assertNotNull(done)
            assertEquals("done", done.message)
            assertEquals(1.0, done.progress)
            assertEquals(listOf("pipeline.json"), done.artifacts)
            assertEquals(dailySteps(), calls.toList())
            val reportFile = temp.resolve("fabrica-guiones").resolve("reportes").resolve("pipeline.json")
            assertTrue(Files.isRegularFile(reportFile), "stored report must exist")
            val artifact =
                temp
                    .resolve("jobs")
                    .resolve(id)
                    .resolve("package")
                    .resolve("pipeline.json")
            assertTrue(Files.isRegularFile(artifact), "job artifact must exist")
        }
    }

    @Test
    fun `zero accounts answers 409 and enqueues nothing`() {
        testApplication {
            val jobs = pipelineJobs(fakeExecutors(CopyOnWriteArrayList()))
            application {
                registerStudioRoutes(
                    ProjectStore(temp.resolve("projects")),
                    authToken = "secret",
                    jobs = jobs,
                    workspaceRoot = temp,
                    accountStore = FileAccountStore(temp),
                )
            }

            val response =
                client.postJson(
                    "/api/pipeline/run",
                    testJson.encodeToString(PipelineRunRequest(listOf("daily"))),
                )

            assertEquals(HttpStatusCode.Conflict, response.status)
            assertTrue(response.bodyAsText().contains("No accounts configured"), "409 body")
            assertTrue(jobs.list().isEmpty(), "no ghost job may be persisted")
        }
    }

    @Test
    fun `unknown stage empty stages and unknown fields answer 400`() {
        testApplication {
            createAccount()
            val jobs = pipelineJobs(fakeExecutors(CopyOnWriteArrayList()))
            application {
                registerStudioRoutes(
                    ProjectStore(temp.resolve("projects")),
                    authToken = "secret",
                    jobs = jobs,
                    workspaceRoot = temp,
                    accountStore = FileAccountStore(temp),
                )
            }

            val unknown =
                client.postJson(
                    "/api/pipeline/run",
                    testJson.encodeToString(PipelineRunRequest(listOf("monthly"))),
                )
            assertEquals(HttpStatusCode.BadRequest, unknown.status)
            assertTrue(unknown.bodyAsText().contains("monthly"), "unknown stage body")

            val empty =
                client.postJson(
                    "/api/pipeline/run",
                    testJson.encodeToString(PipelineRunRequest(emptyList())),
                )
            assertEquals(HttpStatusCode.BadRequest, empty.status)
            assertTrue(empty.bodyAsText().contains("stages must not be empty"), "empty body")

            val bogus = client.postJson("/api/pipeline/run", """{"stages":["daily"],"bogus":1}""")
            assertEquals(HttpStatusCode.BadRequest, bogus.status)
            assertTrue(bogus.bodyAsText().contains("malformed request"), "unknown field body")
        }
    }

    @Test
    fun `run route requires auth`() {
        testApplication {
            createAccount()
            val jobs = pipelineJobs(fakeExecutors(CopyOnWriteArrayList()))
            application {
                registerStudioRoutes(
                    ProjectStore(temp.resolve("projects")),
                    authToken = "secret",
                    jobs = jobs,
                    workspaceRoot = temp,
                    accountStore = FileAccountStore(temp),
                )
            }

            val response =
                client.postJson(
                    "/api/pipeline/run",
                    testJson.encodeToString(PipelineRunRequest(listOf("daily"))),
                    token = null,
                )
            assertEquals(HttpStatusCode.Unauthorized, response.status)
        }
    }

    @Test
    fun `queue full answers 503 with retry-after`() {
        val calls = CopyOnWriteArrayList<String>()
        val gate = CountDownLatch(1)
        val started = CountDownLatch(1)
        val firstTool = dailySteps().first()
        testApplication {
            createAccount()
            val jobs =
                pipelineJobs(
                    fakeExecutors(calls, gateTool = firstTool, gate = gate, started = started),
                    maxQueuedJobs = 1,
                )
            application {
                registerStudioRoutes(
                    ProjectStore(temp.resolve("projects")),
                    authToken = "secret",
                    jobs = jobs,
                    workspaceRoot = temp,
                    accountStore = FileAccountStore(temp),
                )
            }
            val body = testJson.encodeToString(PipelineRunRequest(listOf("daily")))

            assertEquals(HttpStatusCode.Accepted, client.postJson("/api/pipeline/run", body).status)
            assertTrue(started.await(15, TimeUnit.SECONDS), "first job must be running")
            assertEquals(HttpStatusCode.Accepted, client.postJson("/api/pipeline/run", body).status)
            val full = client.postJson("/api/pipeline/run", body)
            assertEquals(HttpStatusCode.ServiceUnavailable, full.status)
            assertEquals("30", full.headers[HttpHeaders.RetryAfter])
            gate.countDown()
        }
    }

    @Test
    fun `progress reports stage and tool while a step is blocked`() {
        runBlocking {
            val calls = CopyOnWriteArrayList<String>()
            val gate = CountDownLatch(1)
            val started = CountDownLatch(1)
            val jobs =
                pipelineJobs(
                    fakeExecutors(calls, gateTool = dailySteps().first(), gate = gate, started = started),
                )
            val submitted = jobs.submitPipeline(listOf("daily"), strict = false, resume = false)

            assertTrue(started.await(15, TimeUnit.SECONDS), "first step must start")
            val running = jobs.get(submitted.id)
            assertEquals(StudioJob.RUNNING, running?.status)
            assertEquals("daily/${dailySteps().first()}", running?.message)
            assertEquals(0.0, running?.progress)

            gate.countDown()
            val done = awaitStatus(jobs, submitted.id, StudioJob.DONE)
            assertEquals(1.0, done?.progress)
            assertEquals("done", done?.message)
        }
    }

    @Test
    fun `cancel queued pipeline job never runs a step`() {
        runBlocking {
            val calls = CopyOnWriteArrayList<String>()
            val gate = CountDownLatch(1)
            val started = CountDownLatch(1)
            val jobs =
                pipelineJobs(
                    fakeExecutors(calls, gateTool = dailySteps().first(), gate = gate, started = started),
                )
            val first = jobs.submitPipeline(listOf("daily"), strict = false, resume = false)
            assertTrue(started.await(15, TimeUnit.SECONDS), "first job must be running")

            val queued = jobs.submitPipeline(listOf("daily"), strict = false, resume = false)
            assertEquals(StudioJob.CANCELLED, jobs.cancel(queued.id)?.status)

            gate.countDown()
            assertNotNull(awaitStatus(jobs, first.id, StudioJob.DONE))
            val persisted = jobs.get(queued.id)
            assertEquals(StudioJob.CANCELLED, persisted?.status)
            assertNull(persisted?.error)
            assertEquals(dailySteps(), calls.toList())
        }
    }

    @Test
    fun `cancel running stops before the next step and keeps the previous report`() {
        runBlocking {
            val reportes = temp.resolve("fabrica-guiones").resolve("reportes")
            Files.createDirectories(reportes)
            Files.writeString(reportes.resolve("pipeline.json"), "previous-report")

            val calls = CopyOnWriteArrayList<String>()
            val gate = CountDownLatch(1)
            val started = CountDownLatch(1)
            val renderRunner = QuickRenderRunner()
            val jobs =
                pipelineJobs(
                    fakeExecutors(calls, gateTool = dailySteps().first(), gate = gate, started = started),
                    renderRunner = renderRunner,
                )
            val submitted = jobs.submitPipeline(listOf("daily"), strict = false, resume = false)
            assertTrue(started.await(15, TimeUnit.SECONDS), "first step must start")

            assertEquals(StudioJob.CANCELLED, jobs.cancel(submitted.id)?.status)
            gate.countDown()

            val probe =
                jobs.submit(
                    RenderSpec(
                        slug = "probe",
                        script = Path.of("probe.yaml"),
                        narration = Path.of("probe.wav"),
                    ),
                )
            assertNotNull(awaitStatus(jobs, probe.id, StudioJob.DONE))
            assertEquals(listOf(dailySteps().first()), calls.toList())
            assertEquals(
                "previous-report",
                Files.readString(reportes.resolve("pipeline.json")),
            )
            val persisted = jobs.get(submitted.id)
            assertEquals(StudioJob.CANCELLED, persisted?.status)
            assertNull(persisted?.error)
        }
    }

    @Test
    fun `strict finishes done with the failure count in the message`() {
        runBlocking {
            val calls = CopyOnWriteArrayList<String>()
            val jobs =
                pipelineJobs(
                    fakeExecutors(calls, verdicts = mapOf(dailySteps().first() to StepVerdict(false, "broken"))),
                )

            val submitted = jobs.submitPipeline(listOf("daily"), strict = true, resume = false)
            val done = awaitStatus(jobs, submitted.id, StudioJob.DONE)

            assertNotNull(done)
            assertEquals("done: 1 failed", done.message)
            assertEquals(listOf(dailySteps().first()), calls.toList())
        }
    }

    @Test
    fun `resume skips tools passed in the previous report`() {
        runBlocking {
            val firstTool = dailySteps().first()
            val previous =
                PipelineRunReport(
                    stages = listOf("daily"),
                    steps =
                        dailySteps().map { tool ->
                            PipelineStepOutcome(
                                stage = "daily",
                                tool = tool,
                                status = if (tool == firstTool) "PASSED" else "FAILED",
                            )
                        },
                    failures = dailySteps().size - 1,
                )
            PipelineStepWiring.writeReport(temp, previous)

            val calls = CopyOnWriteArrayList<String>()
            val jobs = pipelineJobs(fakeExecutors(calls))
            val submitted = jobs.submitPipeline(listOf("daily"), strict = false, resume = true)
            val done = awaitStatus(jobs, submitted.id, StudioJob.DONE)

            assertNotNull(done)
            assertEquals(dailySteps().drop(1), calls.toList())
        }
    }

    @Test
    fun `legacy job record without kind decodes as render and lists`() {
        val jobDir = temp.resolve("jobs").resolve("job-legacy1")
        Files.createDirectories(jobDir)
        Files.writeString(
            jobDir.resolve("job.json"),
            """{"id":"job-legacy1","slug":"demo","status":"done","progress":1.0,""" +
                """"message":"done","artifacts":[],"error":null,"script":"s.yaml","narration":"n.wav"}""" + "\n",
        )
        val jobs = pipelineJobs(fakeExecutors(CopyOnWriteArrayList()))

        val loaded = jobs.get("job-legacy1")
        assertEquals(StudioJob.KIND_RENDER, loaded?.kind)
        assertEquals(emptyList(), loaded?.stages)
        assertTrue(jobs.list().any { it.id == "job-legacy1" }, "legacy job must list")
    }

    @Test
    fun `queued pipeline job recovers after restart`() {
        runBlocking {
            val jobDir = temp.resolve("jobs").resolve("job-pipe1")
            Files.createDirectories(jobDir)
            val seeded =
                StudioJob(
                    id = "job-pipe1",
                    slug = "pipeline",
                    status = StudioJob.QUEUED,
                    kind = StudioJob.KIND_PIPELINE,
                    stages = listOf("daily"),
                    createdAt = 1,
                )
            Files.writeString(
                jobDir.resolve("job.json"),
                Json {
                    prettyPrint = true
                    encodeDefaults = true
                }.encodeToString(seeded) + "\n",
            )

            val calls = CopyOnWriteArrayList<String>()
            val jobs = pipelineJobs(fakeExecutors(calls))
            val done = awaitStatus(jobs, "job-pipe1", StudioJob.DONE)

            assertNotNull(done)
            assertEquals("done", done.message)
            assertEquals(dailySteps(), calls.toList())
        }
    }

    @Test
    fun `direct submit respects the queue cap`() {
        runBlocking {
            val calls = CopyOnWriteArrayList<String>()
            val gate = CountDownLatch(1)
            val started = CountDownLatch(1)
            val jobs =
                pipelineJobs(
                    fakeExecutors(calls, gateTool = dailySteps().first(), gate = gate, started = started),
                    maxQueuedJobs = 1,
                )
            jobs.submitPipeline(listOf("daily"), strict = false, resume = false)
            assertTrue(started.await(15, TimeUnit.SECONDS), "first job must be running")
            jobs.submitPipeline(listOf("daily"), strict = false, resume = false)

            assertFailsWith<QueueFullException> {
                jobs.submitPipeline(listOf("daily"), strict = false, resume = false)
            }
            gate.countDown()
        }
    }

    @Test
    fun `rate limit applies to the run route`() {
        testApplication {
            createAccount()
            val jobs = pipelineJobs(fakeExecutors(CopyOnWriteArrayList()))
            application {
                registerStudioRoutes(
                    ProjectStore(temp.resolve("projects")),
                    authToken = "secret",
                    jobs = jobs,
                    workspaceRoot = temp,
                    accountStore = FileAccountStore(temp),
                    options =
                        StudioRouteOptions(
                            rateLimit =
                                RateLimitConfig(
                                    perIpPerMinute = 2,
                                    perTokenPerMinute = 100,
                                    failedAuthPerMinute = 100,
                                ),
                        ),
                )
            }
            val body = testJson.encodeToString(PipelineRunRequest(listOf("daily")))
            assertEquals(HttpStatusCode.Accepted, client.postJson("/api/pipeline/run", body).status)
            assertEquals(HttpStatusCode.Accepted, client.postJson("/api/pipeline/run", body).status)
            assertEquals(HttpStatusCode.TooManyRequests, client.postJson("/api/pipeline/run", body).status)
        }
    }
}
