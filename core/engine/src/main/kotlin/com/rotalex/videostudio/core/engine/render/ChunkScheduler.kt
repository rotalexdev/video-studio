package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.FrameChunk
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Executor pool a scheduled chunk unit runs on (strict-engine Phase 4). */
enum class ChunkPool {
    RENDER,
    IO,
}

/** One schedulable chunk of work. [id] is its stable identity in assembly order. */
data class ScheduledUnit<T>(
    val id: String,
    val chunk: FrameChunk,
    val pool: ChunkPool,
    val work: (ScheduledUnit<T>) -> T,
)

/** One finished unit: exactly one of [value]/[error] is set. */
data class ScheduledOutcome<T>(
    val unit: ScheduledUnit<T>,
    val value: T?,
    val error: Throwable?,
    val durationMs: Long,
)

/** Scheduler tuning: pool sizes, byte budget, reservation size and splitting thresholds. */
data class ChunkSchedulerConfig(
    val maxParallel: Int,
    val ioParallel: Int,
    val budgetBytes: Long,
    val bytesPerFrame: Long,
    val splitThresholdMs: Long,
    val minSplitFrames: Int,
    val maxChunkRetries: Int = ChunkScheduler.DEFAULT_MAX_CHUNK_RETRIES,
)

/**
 * Parallel chunk scheduler (strict-engine Phase 4).
 *
 * Units start in submission order (earliest pending chunk is the
 * critical path) subject to an in-flight byte budget: before a
 * unit starts it reserves `frameCount * bytesPerFrame`, and
 * budget is released only when the unit is assembled in order —
 * so completed-but-unassembled chunks keep holding budget and
 * the reorder window toward the encoder stays bounded by it. A
 * single unit always progresses, even if its reservation exceeds
 * the whole budget. Render and cache-I/O work run on separate
 * pools sized by the caller.
 *
 * A unit slower than [splitThresholdMs] splits the next
 * unstarted render unit of at least `2 * [minSplitFrames]` frames
 * into two halves. Transient `IllegalStateException` failures
 * requeue within a per-job retry budget ([maxChunkRetries]
 * total). Cancellation (via [isCancelled] polling or thread
 * interrupt of the calling thread) shuts both pools down and
 * throws [CancellationException]; in-flight renders are
 * interrupted (and their child processes destroyed by
 * `ProcessCommandRunner`).
 */

class ChunkScheduler(
    private val config: ChunkSchedulerConfig,
    private val isCancelled: () -> Boolean = { false },
    private val ticker: () -> Long = { System.nanoTime() },
) {
    fun <T> run(
        units: List<ScheduledUnit<T>>,
        onAssembled: (ScheduledOutcome<T>) -> Unit,
    ): List<ScheduledOutcome<T>> {
        if (units.isEmpty()) return emptyList()
        val renderPool =
            Executors.newFixedThreadPool(config.maxParallel.coerceAtLeast(1), daemonFactory("chunk-render"))
        val ioPool =
            Executors.newFixedThreadPool(config.ioParallel.coerceAtLeast(1), daemonFactory("chunk-io"))
        val state = SchedulerState(units)
        try {
            return drive(state, renderPool, ioPool, onAssembled)
        } catch (error: CancellationException) {
            throw error
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException("chunk scheduler interrupted")
        } finally {
            renderPool.shutdownNow()
            ioPool.shutdownNow()
        }
    }

    private fun <T> drive(
        state: SchedulerState<T>,
        renderPool: ExecutorService,
        ioPool: ExecutorService,
        onAssembled: (ScheduledOutcome<T>) -> Unit,
    ): List<ScheduledOutcome<T>> {
        val outcomes = mutableListOf<ScheduledOutcome<T>>()
        while (state.assembledCount < state.expectedOrder.size) {
            checkCancelled()
            state.tryStartNext(renderPool, ioPool)
            val nextId = state.expectedOrder[state.assembleIndex]
            val outcome = state.awaitOutcome(nextId, renderPool, ioPool)
            if (outcome != null) {
                if (outcome.error == null) {
                    onAssembled(outcome)
                    state.release(outcome)
                    outcomes += outcome
                    state.maybeSplitAfter(outcome)
                } else {
                    // Requeues within the retry budget or throws the failure.
                    state.retryOrThrow(outcome)
                }
            }
        }
        return outcomes
    }

    private fun checkCancelled() {
        if (isCancelled() || Thread.currentThread().isInterrupted) {
            throw CancellationException("chunk scheduling cancelled")
        }
    }

    private inner class Entry<T>(
        val unit: ScheduledUnit<T>,
        val reservationBytes: Long,
    )

    private inner class SchedulerState<T>(
        units: List<ScheduledUnit<T>>,
    ) {
        private val lock = ReentrantLock()
        private val completed = lock.newCondition()
        private val pending = mutableListOf<Entry<T>>()
        private val results = mutableMapOf<String, ScheduledOutcome<T>>()
        val expectedOrder: MutableList<String> = units.map { it.id }.toMutableList()
        var assembleIndex: Int = 0
        var assembledCount: Int = 0
        var retriesUsed: Int = 0
        private var inFlightBytes: Long = 0
        private var renderRunning: Int = 0
        private var ioRunning: Int = 0

        init {
            units.forEach { unit -> pending += Entry(unit, reservationFor(unit.chunk)) }
        }

        fun tryStartNext(
            renderPool: ExecutorService,
            ioPool: ExecutorService,
        ) {
            lock.withLock { tryStartNextLocked(renderPool, ioPool) }
        }

        private fun tryStartNextLocked(
            renderPool: ExecutorService,
            ioPool: ExecutorService,
        ) {
            var progressed = true
            while (progressed && pending.isNotEmpty()) {
                progressed = false
                val index =
                    pending.indexOfFirst { entry ->
                        val poolFree =
                            if (entry.unit.pool == ChunkPool.RENDER) {
                                renderRunning < config.maxParallel
                            } else {
                                ioRunning < config.ioParallel
                            }
                        poolFree &&
                            (inFlightBytes == 0L || inFlightBytes + entry.reservationBytes <= config.budgetBytes)
                    }
                if (index >= 0) {
                    val next = pending.removeAt(index)
                    inFlightBytes += next.reservationBytes
                    if (next.unit.pool == ChunkPool.RENDER) renderRunning++ else ioRunning++
                    val pool = if (next.unit.pool == ChunkPool.RENDER) renderPool else ioPool
                    pool.execute { runEntry(next) }
                    progressed = true
                }
            }
        }

        fun awaitOutcome(
            id: String,
            renderPool: ExecutorService,
            ioPool: ExecutorService,
        ): ScheduledOutcome<T>? {
            val ready =
                lock.withLock {
                    var current = results[id]
                    while (current == null) {
                        completed.await(AWAIT_POLL_MS, TimeUnit.MILLISECONDS)
                        current = results[id]
                        if (current == null) {
                            // Cancellation must break the wait promptly even while a unit runs:
                            // the drive thread would otherwise sleep until that unit finishes.
                            checkCancelled()
                            // No completion signal will ever arrive for units that never
                            // started: re-submit on every timeout so capacity cannot stall.
                            tryStartNextLocked(renderPool, ioPool)
                        }
                    }
                    current
                }
            return ready
        }

        fun release(outcome: ScheduledOutcome<T>) {
            lock.withLock {
                inFlightBytes -= reservationFor(outcome.unit.chunk)
                results.remove(outcome.unit.id)
                assembleIndex++
                assembledCount++
            }
        }

        /** Requeues a transiently failed unit within the per-job retry budget; true when requeued. */
        fun retryOrThrow(outcome: ScheduledOutcome<T>): Boolean {
            val error = outcome.error ?: return false
            val retryable =
                error is IllegalStateException && !isCancelled() && retriesUsed < config.maxChunkRetries
            if (!retryable) throw error
            lock.withLock {
                retriesUsed++
                results.remove(outcome.unit.id)
                inFlightBytes -= reservationFor(outcome.unit.chunk)
                pending.addFirst(Entry(outcome.unit, reservationFor(outcome.unit.chunk)))
            }
            return true
        }

        fun maybeSplitAfter(completedOutcome: ScheduledOutcome<T>) {
            if (completedOutcome.durationMs <= config.splitThresholdMs) return
            lock.withLock {
                val index =
                    pending.indexOfFirst { entry ->
                        entry.unit.pool == ChunkPool.RENDER && entry.unit.chunk.frameCount >= 2 * config.minSplitFrames
                    }
                if (index < 0) return
                val parent = pending.removeAt(index)
                val children = splitUnit(parent.unit)
                val orderIndex = expectedOrder.indexOf(parent.unit.id)
                expectedOrder.removeAt(orderIndex)
                expectedOrder.addAll(orderIndex, children.map { it.id })
                children.asReversed().forEach { child ->
                    pending.add(index, Entry(child, reservationFor(child.chunk)))
                }
            }
        }

        private fun splitUnit(unit: ScheduledUnit<T>): List<ScheduledUnit<T>> {
            val firstCount = unit.chunk.frameCount / 2
            val first =
                unit.chunk.copy(frameCount = firstCount)
            val second =
                unit.chunk.copy(
                    startFrame = unit.chunk.startFrame + firstCount,
                    frameCount = unit.chunk.frameCount - firstCount,
                )
            return listOf(
                unit.copy(id = unit.id + "a", chunk = first),
                unit.copy(id = unit.id + "b", chunk = second),
            )
        }

        // Worker failures are captured as outcomes by design (the assembler thread rethrows in order).
        @Suppress("TooGenericExceptionCaught")
        private fun runEntry(entry: Entry<T>) {
            val startNs = ticker()
            val outcome =
                try {
                    if (isCancelled()) {
                        ScheduledOutcome(entry.unit, null, CancellationException("cancelled"), elapsedMs(startNs))
                    } else {
                        ScheduledOutcome(entry.unit, entry.unit.work(entry.unit), null, elapsedMs(startNs))
                    }
                } catch (error: InterruptedException) {
                    Thread.currentThread().interrupt()
                    ScheduledOutcome(entry.unit, null, CancellationException("interrupted"), elapsedMs(startNs))
                } catch (error: Exception) {
                    ScheduledOutcome(entry.unit, null, error, elapsedMs(startNs))
                }
            lock.withLock {
                if (entry.unit.pool == ChunkPool.RENDER) renderRunning-- else ioRunning--
                results[entry.unit.id] = outcome
                completed.signalAll()
            }
        }

        private fun reservationFor(chunk: FrameChunk): Long = chunk.frameCount.toLong() * config.bytesPerFrame

        private fun elapsedMs(startNs: Long): Long = (ticker() - startNs) / NANOS_PER_MS
    }

    private fun daemonFactory(prefix: String): ThreadFactory =
        ThreadFactory { runnable ->
            Thread(runnable, "$prefix-${System.nanoTime()}").apply { isDaemon = true }
        }

    companion object {
        const val DEFAULT_MAX_CHUNK_RETRIES: Int = 2
        private const val NANOS_PER_MS: Long = 1_000_000L
        private const val AWAIT_POLL_MS: Long = 25L
    }
}
