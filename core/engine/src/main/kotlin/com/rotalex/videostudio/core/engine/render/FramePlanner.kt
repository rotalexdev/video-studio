package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.FramePlan
import com.rotalex.videostudio.core.domain.FrameSpec
import com.rotalex.videostudio.core.domain.Script
import kotlin.math.round

/**
 * Builds the deterministic frame plan of a [Script] at 30 fps.
 *
 * Beat boundaries are cumulative (`round(t_out * 30)`, clamped to be
 * monotonic and to the total), and the last boundary is forced to the
 * total frame count so the last beat absorbs rounding residue and the
 * per-beat counts always sum to `totalFrames`.
 */
class FramePlanner {
    fun plan(
        script: Script,
        slug: String,
    ): FramePlan {
        val duration =
            script.duration?.takeIf { it != 0.0 }
                ?: script.beats.lastOrNull()?.tOut
                ?: 0.0
        if (script.beats.isEmpty()) {
            return FramePlan(
                slug = slug,
                durationS = duration,
                fps = FPS,
                totalFrames = 0,
                hookFrames = 0,
                frames = emptyList(),
            )
        }

        val totalFrames = round(duration * FPS).toInt().coerceAtLeast(0)
        val boundaries = computeBoundaries(script, totalFrames)

        val frames = buildFrames(script, boundaries, totalFrames)

        return FramePlan(
            slug = slug,
            durationS = duration,
            fps = FPS,
            totalFrames = totalFrames,
            hookFrames = boundaries.firstOrNull() ?: 0,
            frames = frames,
        )
    }

    /**
     * Planned frame count per beat, in script order, using the
     * same cumulative boundaries as [plan]. A beat rounding to
     * the previous boundary plans to zero frames; production
     * validation rejects those beats by name instead of silently
     * dropping their content (fix-batch §4).
     */
    internal fun plannedBeatFrameCounts(script: Script): List<Int> {
        if (script.beats.isEmpty()) return emptyList()
        val duration =
            script.duration?.takeIf { it != 0.0 }
                ?: script.beats.lastOrNull()?.tOut
                ?: 0.0
        val totalFrames = round(duration * FPS).toInt().coerceAtLeast(0)
        val boundaries = computeBoundaries(script, totalFrames)
        val counts = mutableListOf<Int>()
        var previous = 0
        for (boundary in boundaries) {
            counts += boundary - previous
            previous = boundary
        }
        return counts
    }

    private fun computeBoundaries(
        script: Script,
        totalFrames: Int,
    ): MutableList<Int> {
        val boundaries = mutableListOf<Int>()
        var previous = 0
        for (beat in script.beats) {
            val boundary =
                round(beat.tOut * FPS)
                    .toInt()
                    .coerceAtLeast(previous)
                    .coerceAtMost(totalFrames)
            boundaries += boundary
            previous = boundary
        }
        boundaries[boundaries.lastIndex] = totalFrames
        return boundaries
    }

    private fun buildFrames(
        script: Script,
        boundaries: List<Int>,
        totalFrames: Int,
    ): List<FrameSpec> {
        val frames = mutableListOf<FrameSpec>()
        var beatIndex = 0
        for (index in 0 until totalFrames) {
            while (beatIndex < boundaries.lastIndex && index >= boundaries[beatIndex]) {
                beatIndex++
            }
            val beat = script.beats[beatIndex]
            val cueStart =
                if (beatIndex == 0) {
                    0
                } else {
                    boundaries[beatIndex - 1]
                }
            val cueEnd = boundaries[beatIndex] - 1
            frames +=
                FrameSpec(
                    index = index,
                    t = index / FPS.toDouble(),
                    beatId = beat.id,
                    onScreen = beat.onScreen,
                    onText = beat.onText,
                    stack = beat.stack,
                    cueStartFrame = cueStart,
                    cueEndFrame = cueEnd,
                    cardParams = beat.cardParams,
                    continuityKey = beat.continuityKey,
                )
        }
        return frames
    }

    private companion object {
        const val FPS = 30
    }
}

/**
 * Splits a frame count into sequential render chunks (default 120
 * frames, valid range 60–240). Chunks execute sequentially by default;
 * resumability is by chunk identity (index/start/count).
 */
class ChunkPlanner {
    fun plan(
        totalFrames: Int,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
    ): List<FrameChunk> {
        require(chunkSize in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE) {
            "chunk size must be between $MIN_CHUNK_SIZE and $MAX_CHUNK_SIZE"
        }
        require(totalFrames >= 0) { "totalFrames must not be negative" }
        if (totalFrames == 0) return emptyList()

        val chunks = mutableListOf<FrameChunk>()
        var start = 0
        var index = 0
        while (start < totalFrames) {
            val count = minOf(chunkSize, totalFrames - start)
            chunks += FrameChunk(index = index, startFrame = start, frameCount = count)
            start += count
            index++
        }
        return chunks
    }

    companion object {
        const val DEFAULT_CHUNK_SIZE = 120
        const val MIN_CHUNK_SIZE = 60
        const val MAX_CHUNK_SIZE = 240
    }
}
