package com.rotalex.videostudio.render

/**
 * Absolute cue timing beside the legacy cue-local [phase]
 * (preset contract v2, §4.1). Pure values computed by
 * [SceneRenderer] once per frame from the cue and frame index —
 * no clocks, no carried state. `phase` keeps its exact legacy
 * formula, so `phase == timeInCueS / durationS` (same `+1`
 * convention) and existing cards are unaffected; only opt-in
 * cards read this. Seconds-family springs become usable in cards
 * through it, e.g. `Motion.springAt(timing.timeInCueS, 14f, 0.85f)`.
 */
data class CueTiming(
    val phase: Float,
    val frameIndex: Int,
    val cueStartFrame: Int,
    val cueEndFrame: Int,
    val fps: Int,
    val enterProgress: Float,
    val exitProgress: Float,
    val continuityPhase: Float,
    val previousCardId: String?,
    val nextCardId: String?,
) {
    val durationFrames: Int get() = cueEndFrame - cueStartFrame + 1

    val durationS: Float get() = durationFrames.toFloat() / fps.toFloat()

    val timeInCueS: Float get() = (frameIndex - cueStartFrame + 1).toFloat() / fps.toFloat()

    val timeRemainingS: Float get() = (cueEndFrame - frameIndex).toFloat() / fps.toFloat()

    val isFirstFrame: Boolean get() = frameIndex == cueStartFrame

    val isLastFrame: Boolean get() = frameIndex == cueEndFrame

    companion object {
        /** Preview/default timing: 1s cue at 30fps, final frame. */
        val Preview: CueTiming =
            CueTiming(
                phase = 1f,
                frameIndex = 29,
                cueStartFrame = 0,
                cueEndFrame = 29,
                fps = 30,
                enterProgress = 1f,
                exitProgress = 0f,
                continuityPhase = 1f,
                previousCardId = null,
                nextCardId = null,
            )
    }
}
