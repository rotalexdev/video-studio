package com.rotalex.videostudio.studio.server

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioQueueTest {

    @TempDir
    lateinit var temp: Path

    private val services = mutableListOf<JobService>()

    @AfterEach
    fun stopServices() {
        services.forEach { it.close() }
        services.clear()
    }

    private class BlockingRunner : RenderRunner {
        val started = CopyOnWriteArrayList<String>()
        val running = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val release = CountDownLatch(1)

        override fun run(
            spec: RenderSpec,
            packageDir: Path,
            onProgress: (Double, String) -> Unit,
        ): List<String> {
            started += spec.slug
            val now = running.incrementAndGet()
            maxConcurrent.updateAndGet { maxOf(it, now) }
            try {
                release.await(30, TimeUnit.SECONDS)
            } finally {
                running.decrementAndGet()
            }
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

    private fun spec(slug: String) = RenderSpec(
        slug = slug,
        script = temp.resolve("scripts/demo.yaml"),
        narration = temp.resolve("audio/demo.wav"),
    )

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
    fun `concurrency is bounded and starts are fifo`() = runBlocking {
        writeInputs()
        val runner = BlockingRunner()
        val jobs = JobService(temp, runner, pollMillis = 5, concurrency = 2)
        services += jobs

        val first = jobs.submit(spec("one"))
        val second = jobs.submit(spec("two"))
        val third = jobs.submit(spec("three"))

        val deadline = System.currentTimeMillis() + 15_000
        while (runner.started.size < 2 && System.currentTimeMillis() < deadline) {
            delay(25)
        }
        assertEquals(2, runner.started.size, "started: ${runner.started}")
        assertEquals(listOf("one", "two"), runner.started.toList())
        assertEquals(StudioJob.QUEUED, jobs.get(third.id)?.status)

        runner.release.countDown()
        assertEquals(StudioJob.DONE, awaitStatus(jobs, third.id, StudioJob.DONE)?.status)
        assertEquals(StudioJob.DONE, awaitStatus(jobs, first.id, StudioJob.DONE)?.status)
        assertEquals(2, runner.maxConcurrent.get())
        assertEquals(listOf("one", "two", "three"), runner.started.toList())
    }

    @Test
    fun `queued jobs resume and running jobs fail after a restart`() = runBlocking {
        writeInputs()
        val jobsDir = temp.resolve("jobs")
        val queued = StudioJob(
            id = "job-queued1",
            slug = "queued-one",
            status = StudioJob.QUEUED,
            script = temp.resolve("scripts/demo.yaml").toString(),
            narration = temp.resolve("audio/demo.wav").toString(),
        )
        val runningJob = StudioJob(
            id = "job-running",
            slug = "running-one",
            status = StudioJob.RUNNING,
            script = temp.resolve("scripts/demo.yaml").toString(),
            narration = temp.resolve("audio/demo.wav").toString(),
        )
        val json = Json { prettyPrint = true; encodeDefaults = true }
        listOf(queued, runningJob).forEach { job ->
            val dir = jobsDir.resolve(job.id)
            Files.createDirectories(dir)
            Files.writeString(dir.resolve("job.json"), json.encodeToString(job) + "\n")
        }

        val runner = object : RenderRunner {
            val slugs = CopyOnWriteArrayList<String>()
            override fun run(
                spec: RenderSpec,
                packageDir: Path,
                onProgress: (Double, String) -> Unit,
            ): List<String> {
                slugs += spec.slug
                Files.createDirectories(packageDir)
                return listOf("render.mp4")
            }
        }
        val jobs = JobService(temp, runner, pollMillis = 5, concurrency = 1)
        services += jobs

        val recovered = awaitStatus(jobs, queued.id, StudioJob.DONE)
        assertEquals(StudioJob.DONE, recovered?.status)
        assertEquals(listOf("queued-one"), runner.slugs.toList())

        val failed = jobs.get(runningJob.id)
        assertEquals(StudioJob.FAILED, failed?.status)
        assertTrue(
            failed?.error.orEmpty().contains("restart"),
            "error: ${failed?.error}",
        )
    }

    @Test
    fun `concurrency below one is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            JobService(temp, BlockingRunner(), concurrency = 0)
        }
    }
}
