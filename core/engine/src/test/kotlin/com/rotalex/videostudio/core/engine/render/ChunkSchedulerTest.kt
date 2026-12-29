package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.FrameChunk
import org.junit.jupiter.api.Test
import java.util.Collections
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ChunkSchedulerTest {
    private fun config(
        maxParallel: Int = 2,
        budgetBytes: Long = 10_000,
        splitThresholdMs: Long = Long.MAX_VALUE,
    ) = ChunkSchedulerConfig(
        maxParallel = maxParallel,
        ioParallel = 1,
        budgetBytes = budgetBytes,
        bytesPerFrame = 100,
        splitThresholdMs = splitThresholdMs,
        minSplitFrames = 60,
    )

    private fun unit(
        id: String,
        startFrame: Int,
        frameCount: Int,
        pool: ChunkPool = ChunkPool.RENDER,
        work: (ScheduledUnit<String>) -> String,
    ): ScheduledUnit<String> =
        ScheduledUnit(
            id = id,
            chunk = FrameChunk(index = startFrame / 60, startFrame = startFrame, frameCount = frameCount),
            pool = pool,
            work = work,
        )

    @Test
    fun `byte budget blocks the second unit until the first assembles`() {
        // Budget fits exactly one 1-frame unit (100 bytes): unit 2 must not execute
        // while unit 1 is still running, and assembly stays in order regardless.
        val releaseFirst = CountDownLatch(1)
        val firstRunning = CountDownLatch(1)
        val secondExecuted =
            java.util.concurrent.atomic
                .AtomicBoolean(false)
        val assembled = Collections.synchronizedList(mutableListOf<String>())
        val scheduler =
            ChunkScheduler(
                config(maxParallel = 4, budgetBytes = 100),
            )
        val units =
            listOf(
                unit("chunk-000", 0, 1) {
                    firstRunning.countDown()
                    releaseFirst.await(8, TimeUnit.SECONDS)
                    "first"
                },
                unit("chunk-001", 1, 1) {
                    secondExecuted.set(true)
                    "second"
                },
            )
        val failure = arrayOfNulls<Throwable>(1)
        val runner =
            Thread {
                try {
                    scheduler.run(units) { outcome -> assembled += outcome.unit.id }
                } catch (error: Throwable) {
                    failure[0] = error
                }
            }
        runner.start()
        assertTrue(firstRunning.await(5, TimeUnit.SECONDS), "first unit must start")
        Thread.sleep(500)
        assertEquals(false, secondExecuted.get(), "second unit must wait for budget")

        releaseFirst.countDown()
        runner.join(8_000)
        assertNullError(failure[0])
        assertEquals(listOf("chunk-000", "chunk-001"), assembled.toList())
        assertEquals(true, secondExecuted.get())
    }

    @Test
    fun `assembly callbacks stay in order when completion is reversed`() {
        val assembled = Collections.synchronizedList(mutableListOf<String>())
        val scheduler = ChunkScheduler(config())
        val units =
            listOf(
                unit("chunk-000", 0, 60) {
                    Thread.sleep(250)
                    "slow"
                },
                unit("chunk-001", 60, 60) { "fast" },
            )

        val outcomes = scheduler.run(units) { outcome -> assembled += outcome.unit.id }

        assertEquals(listOf("chunk-000", "chunk-001"), assembled.toList())
        assertEquals(listOf("slow", "fast"), outcomes.map { it.value })
    }

    @Test
    fun `pools route render and io units separately`() {
        val threadNames = Collections.synchronizedMap(mutableMapOf<String, String>())
        val scheduler = ChunkScheduler(config())
        val units =
            listOf(
                unit("chunk-000", 0, 60, ChunkPool.RENDER) { u ->
                    threadNames[u.id] = Thread.currentThread().name
                    "r"
                },
                unit("chunk-001", 60, 60, ChunkPool.IO) { u ->
                    threadNames[u.id] = Thread.currentThread().name
                    "io"
                },
            )

        scheduler.run(units) { }

        assertTrue(threadNames["chunk-000"]!!.startsWith("chunk-render"), "${threadNames["chunk-000"]}")
        assertTrue(threadNames["chunk-001"]!!.startsWith("chunk-io"), "${threadNames["chunk-001"]}")
    }

    @Test
    fun `expensive chunk splits the next unstarted chunk into halves`() {
        val received = Collections.synchronizedList(mutableListOf<Pair<Int, Int>>())
        val scheduler = ChunkScheduler(config(splitThresholdMs = 1))
        val units =
            listOf(
                unit("chunk-000", 0, 120) { u ->
                    received += u.chunk.startFrame to u.chunk.frameCount
                    Thread.sleep(60)
                    "slow"
                },
                unit("chunk-001", 120, 120) { u ->
                    received += u.chunk.startFrame to u.chunk.frameCount
                    "half"
                },
            )

        val outcomes = scheduler.run(units) { }

        assertEquals(3, outcomes.size)
        assertEquals(
            listOf(0 to 120, 120 to 60, 180 to 60),
            received.toList(),
            "the pending 120-frame chunk must split into two 60-frame halves",
        )
    }

    @Test
    fun `transient failures retry within the per-job budget`() {
        var attempts = 0
        val scheduler = ChunkScheduler(config())
        val flaky =
            unit("chunk-000", 0, 60) {
                attempts++
                if (attempts < 3) check(false) { "transient $attempts" }
                "recovered"
            }

        val outcomes = scheduler.run(listOf(flaky)) { }

        assertEquals("recovered", outcomes.single().value)
        assertEquals(3, attempts)
    }

    @Test
    fun `retry budget exhaustion fails the run`() {
        var attempts = 0
        val scheduler = ChunkScheduler(config())
        val always =
            unit("chunk-000", 0, 60) {
                attempts++
                check(false) { "always fails" }
                error("unreachable")
            }

        val error =
            assertFailsWith<IllegalStateException> {
                scheduler.run(listOf(always)) { }
            }

        assertEquals("always fails", error.message)
        assertEquals(3, attempts, "1 initial + 2 retries from the default budget")
    }

    @Test
    fun `cancellation stops pending units and interrupts the running one`() {
        val cancelled = AtomicBoolean(false)
        val started = CountDownLatch(1)
        val laterStarted = AtomicBoolean(false)
        val scheduler =
            ChunkScheduler(
                config(maxParallel = 1),
                isCancelled = { cancelled.get() },
            )
        val units =
            listOf(
                unit("chunk-000", 0, 60) {
                    started.countDown()
                    CountDownLatch(1).await(10, TimeUnit.SECONDS)
                    "never"
                },
                unit("chunk-001", 60, 60) {
                    laterStarted.set(true)
                    "later"
                },
            )
        val failure = arrayOfNulls<Throwable>(1)
        val runner =
            Thread {
                try {
                    scheduler.run(units) { }
                } catch (error: Throwable) {
                    failure[0] = error
                }
            }
        runner.start()
        assertTrue(started.await(5, TimeUnit.SECONDS))
        cancelled.set(true)
        runner.join(5_000)
        assertTrue(!runner.isAlive, "scheduler runner must stop promptly after cancellation")

        assertTrue(failure[0] is CancellationException, "${failure[0]}")
        assertEquals(false, laterStarted.get())
    }

    private fun assertNullError(error: Throwable?) {
        assertTrue(error == null, "unexpected failure: $error")
    }
}
