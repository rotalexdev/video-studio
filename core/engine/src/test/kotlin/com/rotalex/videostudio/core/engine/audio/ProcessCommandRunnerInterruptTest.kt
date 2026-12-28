package com.rotalex.videostudio.core.engine.audio

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProcessCommandRunnerInterruptTest {
    @Test
    fun `interrupting the caller destroys the child and surfaces cancellation`() {
        assumeTrue(Files.isExecutable(Path.of("/bin/sleep")), "needs /bin/sleep")
        val runner = ProcessCommandRunner(timeoutSeconds = 60)
        val failure = AtomicReference<Throwable?>()
        val worker =
            Thread {
                try {
                    runner.run(listOf("/bin/sleep", "30"))
                } catch (error: Throwable) {
                    failure.set(error)
                }
            }
        worker.start()
        Thread.sleep(400)
        val interruptedAt = System.nanoTime()
        worker.interrupt()
        worker.join(5_000)

        val elapsedMs = (System.nanoTime() - interruptedAt) / 1_000_000
        assertTrue(!worker.isAlive, "worker must finish promptly after interrupt")
        assertTrue(elapsedMs < 4_000, "interrupt took ${elapsedMs}ms")
        assertEquals(true, failure.get() is CancellationException, "${failure.get()}")
    }
}
