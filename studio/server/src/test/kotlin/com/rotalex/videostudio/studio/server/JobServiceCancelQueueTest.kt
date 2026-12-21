package com.rotalex.videostudio.studio.server

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JobServiceCancelQueueTest {
    @TempDir
    lateinit var temp: Path

    private val services = mutableListOf<JobService>()

    @AfterEach
    fun stopServices() {
        services.forEach { it.close() }
        services.clear()
    }

    private fun writeInputs() {
        Files.createDirectories(temp.resolve("scripts"))
        Files.writeString(temp.resolve("scripts/demo.yaml"), "style: test\n")
        Files.createDirectories(temp.resolve("audio"))
        Files.writeString(temp.resolve("audio/demo.wav"), "RIFF")
    }

    private fun spec(slug: String) =
        RenderSpec(
            slug = slug,
            script = temp.resolve("scripts/demo.yaml"),
            narration = temp.resolve("audio/demo.wav"),
        )

    @Suppress("RedundantSuspendModifier") // polls with a suspend timeout helper
    private suspend fun awaitStatus(
        jobs: JobService,
        id: String,
        status: String,
    ) = withTimeoutOrNull(15_000) {
        var current: StudioJob? = null
        while (current == null || current.status != status) {
            current = jobs.get(id)
            if (current?.status != status) delay(25)
        }
        current
    }

    @Suppress("RedundantSuspendModifier") // polls with a suspend timeout helper
    private suspend fun awaitStarted(
        started: CopyOnWriteArrayList<String>,
        count: Int,
    ) {
        withTimeoutOrNull(15_000) {
            while (started.size < count) delay(25)
        }
    }

    /** Runner that reports progress in a loop until released. */
    private class LoopingRunner : RenderRunner {
        val started = CopyOnWriteArrayList<String>()
        val release = CountDownLatch(1)

        override fun run(
            spec: RenderSpec,
            packageDir: Path,
            onProgress: (Double, String) -> Unit,
        ): List<String> {
            started += spec.slug
            var step = 0
            while (release.count > 0) {
                onProgress(0.1 * (step % 8 + 1), "working")
                step++
                Thread.sleep(15)
            }
            Files.createDirectories(packageDir)
            Files.writeString(packageDir.resolve("render.mp4"), "mp4")
            return listOf("render.mp4")
        }
    }

    /** Runner that blocks once and returns without more progress. */
    private class BlockingOnceRunner : RenderRunner {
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

    @Test
    fun `cancel running with progress reports ends cancelled without error`() =
        runBlocking {
            writeInputs()
            val runner = LoopingRunner()
            val jobs = JobService(temp, runner, pollMillis = 5)
            services += jobs

            val job = jobs.submit(spec("loop"))
            awaitStarted(runner.started, 1)
            val cancelled = jobs.cancel(job.id)
            assertEquals(StudioJob.CANCELLED, cancelled?.status)
            assertEquals("cancelled", cancelled?.message)

            val final = awaitStatus(jobs, job.id, StudioJob.CANCELLED)
            assertNotNull(final)
            assertNull(final.error)
            runner.release.countDown()
        }

    @Test
    fun `cancel running that returns silently is never overwritten by done`() =
        runBlocking {
            writeInputs()
            val runner = BlockingOnceRunner()
            val jobs = JobService(temp, runner, pollMillis = 5)
            services += jobs

            val job = jobs.submit(spec("silent"))
            awaitStarted(runner.started, 1)
            assertEquals(StudioJob.CANCELLED, jobs.cancel(job.id)?.status)

            runner.release.countDown()
            delay(400)
            val persisted = jobs.get(job.id)
            assertEquals(StudioJob.CANCELLED, persisted?.status, "persisted: $persisted")
            assertNull(persisted?.error)
        }

    @Test
    fun `sse terminates on cancelled`() =
        runBlocking {
            writeInputs()
            val runner = LoopingRunner()
            val jobs = JobService(temp, runner, pollMillis = 5)
            services += jobs

            val job = jobs.submit(spec("watched"))
            awaitStarted(runner.started, 1)
            val seen = async { withTimeoutOrNull(15_000) { jobs.events(job.id).toList() } }
            delay(150)
            jobs.cancel(job.id)
            val states = seen.await()
            assertNotNull(states)
            assertEquals(StudioJob.CANCELLED, states.last().status)
            runner.release.countDown()
        }

    @Test
    fun `cancel unknown returns null and malformed id throws`() {
        writeInputs()
        val jobs = JobService(temp, BlockingOnceRunner(), pollMillis = 5)
        services += jobs
        assertNull(jobs.cancel("job-unknown9"))
        assertFailsWith<IllegalArgumentException> { jobs.cancel("BAD_ID") }
    }

    @Test
    fun `cancel in dequeue window never invokes the runner`() =
        runBlocking {
            writeInputs()
            val hookEntered = CountDownLatch(1)
            val hookRelease = CountDownLatch(1)
            val started = CopyOnWriteArrayList<String>()
            val runner =
                object : RenderRunner {
                    override fun run(
                        spec: RenderSpec,
                        packageDir: Path,
                        onProgress: (Double, String) -> Unit,
                    ): List<String> {
                        started += spec.slug
                        onProgress(0.5, "working")
                        Files.createDirectories(packageDir)
                        Files.writeString(packageDir.resolve("render.mp4"), "mp4")
                        return listOf("render.mp4")
                    }
                }
            val jobs =
                JobService(
                    temp,
                    runner,
                    pollMillis = 5,
                    concurrency = 1,
                    beforeRunningTransition = {
                        hookEntered.countDown()
                        hookRelease.await(30, TimeUnit.SECONDS)
                    },
                )
            services += jobs

            val victim = jobs.submit(spec("victim"))
            assertTrue(hookEntered.await(15, TimeUnit.SECONDS), "worker must reach the running transition")
            assertEquals(StudioJob.CANCELLED, jobs.cancel(victim.id)?.status)

            hookRelease.countDown()
            val probe = jobs.submit(spec("probe"))
            assertNotNull(awaitStatus(jobs, probe.id, StudioJob.DONE))

            assertEquals(listOf("probe"), started.toList())
            val persisted = jobs.get(victim.id)
            assertEquals(StudioJob.CANCELLED, persisted?.status)
            assertNull(persisted?.error)
        }

    @Test
    fun `queued counter frees the slot after a cancelled job is dequeued`() =
        runBlocking {
            writeInputs()
            val runner = BlockingOnceRunner()
            val jobs = JobService(temp, runner, pollMillis = 5, concurrency = 1, maxQueuedJobs = 1)
            services += jobs

            val running = jobs.submit(spec("one"))
            awaitStarted(runner.started, 1)
            val queued = jobs.submit(spec("two"))
            assertFailsWith<QueueFullException> { jobs.submit(spec("three")) }

            jobs.cancel(queued.id)
            runner.release.countDown()
            awaitStatus(jobs, running.id, StudioJob.DONE)
            delay(300)
            // Cancelled job dequeued and skipped, freeing the waiting slot.
            assertEquals(listOf("one"), runner.started.toList())
            val admitted = jobs.submit(spec("four"))
            assertNotNull(awaitStatus(jobs, admitted.id, StudioJob.DONE))
            assertEquals(listOf("one", "four"), runner.started.toList())
        }

    @Test
    fun `concurrent submits admit exactly the cap beyond the running job`() =
        runBlocking {
            writeInputs()
            val runner = BlockingOnceRunner()
            val jobs = JobService(temp, runner, pollMillis = 5, concurrency = 1, maxQueuedJobs = 10)
            services += jobs

            val running = jobs.submit(spec("running-one"))
            awaitStarted(runner.started, 1)

            val admitted = AtomicInteger(0)
            val rejected = AtomicInteger(0)
            val attempts =
                (1..50).map { index ->
                    async {
                        try {
                            jobs.submit(spec("job-$index"))
                            admitted.incrementAndGet()
                        } catch (full: QueueFullException) {
                            assertTrue(full.max == 10, "cap reported: ${full.message}")
                            rejected.incrementAndGet()
                        }
                    }
                }
            attempts.awaitAll()
            assertEquals(10, admitted.get(), "admitted waiting jobs")
            assertEquals(40, rejected.get(), "rejected submits")
            assertEquals(StudioJob.RUNNING, jobs.get(running.id)?.status)
            runner.release.countDown()
        }

    @Test
    fun `recovery over the cap re-enqueues everything and rejects new submits`() =
        runBlocking {
            writeInputs()
            val dir = temp.resolve("jobs")
            val json =
                Json {
                    prettyPrint = true
                    encodeDefaults = true
                }
            for (index in 1..3) {
                val job =
                    StudioJob(
                        id = "job-seed$index",
                        slug = "seed-$index",
                        status = StudioJob.QUEUED,
                        script = temp.resolve("scripts/demo.yaml").toString(),
                        narration = temp.resolve("audio/demo.wav").toString(),
                    )
                val jobDir = dir.resolve(job.id)
                Files.createDirectories(jobDir)
                Files.writeString(jobDir.resolve("job.json"), json.encodeToString(job) + "\n")
            }
            val runner = BlockingOnceRunner()
            val jobs = JobService(temp, runner, pollMillis = 5, concurrency = 1, maxQueuedJobs = 1)
            services += jobs

            awaitStarted(runner.started, 1)
            assertFailsWith<QueueFullException> { jobs.submit(spec("late")) }

            runner.release.countDown()
            for (index in 1..3) {
                val done = awaitStatus(jobs, "job-seed$index", StudioJob.DONE)
                assertNotNull(done, "seed $index must run despite over-cap recovery")
            }
            assertEquals(3, runner.started.size)
        }

    @Test
    fun `persisted cancelled survives restart untouched and never runs`() =
        runBlocking {
            writeInputs()
            val dir = temp.resolve("jobs")
            val json =
                Json {
                    prettyPrint = true
                    encodeDefaults = true
                }
            val cancelled =
                StudioJob(
                    id = "job-cancelled1",
                    slug = "dead-one",
                    status = StudioJob.CANCELLED,
                    message = "cancelled",
                    script = temp.resolve("scripts/demo.yaml").toString(),
                    narration = temp.resolve("audio/demo.wav").toString(),
                )
            val jobDir = dir.resolve(cancelled.id)
            Files.createDirectories(jobDir)
            Files.writeString(jobDir.resolve("job.json"), json.encodeToString(cancelled) + "\n")

            val started = CopyOnWriteArrayList<String>()
            val runner =
                object : RenderRunner {
                    override fun run(
                        spec: RenderSpec,
                        packageDir: Path,
                        onProgress: (Double, String) -> Unit,
                    ): List<String> {
                        started += spec.slug
                        return listOf("render.mp4")
                    }
                }
            val jobs = JobService(temp, runner, pollMillis = 5)
            services += jobs
            delay(300)

            assertEquals(emptyList(), started.toList())
            val persisted = jobs.get(cancelled.id)
            assertEquals(StudioJob.CANCELLED, persisted?.status)
            assertTrue(persisted?.terminal == true, "cancelled must be terminal: $persisted")
        }

    @Test
    fun `list sorts by createdAt descending with id tie-break`() {
        writeInputs()
        // Jobs never start: seeded persisted records with fixed
        // createdAt values (a=1000, b=c=2000, c.id > b.id).
        val seeded =
            listOf(
                Triple("job-aaa1111", "aaa", 1_000L),
                Triple("job-bbb2222", "bbb", 2_000L),
                Triple("job-ccc3333", "ccc", 2_000L),
            )
        val seedJson = Json { prettyPrint = true; encodeDefaults = true }
        for ((id, slug, createdAt) in seeded) {
            val dir = temp.resolve("jobs").resolve(id)
            Files.createDirectories(dir)
            val job = StudioJob(
                id = id,
                slug = slug,
                status = StudioJob.QUEUED,
                message = "seed",
                script = temp.resolve("scripts/demo.yaml").toString(),
                narration = temp.resolve("audio/demo.wav").toString(),
                createdAt = createdAt,
            )
            Files.writeString(dir.resolve("job.json"), seedJson.encodeToString(job) + "\n")
        }
        val runner = BlockingOnceRunner()
        val jobs =
            JobService(
                workspaceRoot = temp,
                runner = runner,
                pollMillis = 5,
                concurrency = 1,
            )
        services += jobs
        // First seeded job is running and blocked; the other two wait.
        runBlocking { awaitStarted(runner.started, 1) }

        val listed = jobs.list()
        assertEquals(listOf("job-ccc3333", "job-bbb2222", "job-aaa1111"), listed.map { it.id })
        assertEquals(1_000L, jobs.get("job-aaa1111")?.createdAt)
        assertEquals(2_000L, jobs.get("job-bbb2222")?.createdAt)

        val filtered = jobs.list(status = StudioJob.QUEUED)
        assertEquals(2, filtered.size)
        assertEquals(emptyList(), jobs.list(status = StudioJob.DONE))
        assertEquals(listOf("job-ccc3333"), jobs.list(limit = 1).map { it.id })
        runner.release.countDown()
    }
}
