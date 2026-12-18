package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.CardSpec
import com.rotalex.videostudio.core.domain.RenderedFrame
import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue

/**
 * Resolves one frame index of a [Scene] to what is on screen.
 */
fun interface SceneRenderer {
    fun renderFrame(scene: Scene, frameIndex: Int): RenderedFrame
}

/**
 * Pure [SceneRenderer]: the first cue whose frame range contains the
 * index wins; frames outside every cue resolve to no beat/card.
 */
object SimpleSceneRenderer : SceneRenderer {
    override fun renderFrame(scene: Scene, frameIndex: Int): RenderedFrame {
        val cue = scene.cues.firstOrNull { frameIndex in it.startFrame..it.endFrame }
            ?: return RenderedFrame(
                frameIndex = frameIndex,
                beatId = null,
                cardId = null,
                onText = "",
                stack = emptyList(),
            )
        return RenderedFrame(
            frameIndex = frameIndex,
            beatId = cue.beatId,
            cardId = cue.onScreen,
            onText = cue.onText,
            stack = cue.stack,
        )
    }
}

/**
 * The 83-card registry (PLAN §13.9 categories and ids plus the
 * clean-motion additions: gradient drift/pull, gauge, race, stamp,
 * rotating word, line reveal and diagonal wipe, the 37-card
 * expansion across every category, and the 2.5D proof cards:
 * flip reveal, depth extrude and depth stack, plus route-draw
 * and back-pop from the motion-system primitives).
 *
 * `textSlots` marks which cards consume on-screen text today; detailed
 * per-card parameters are refined by the card implementation units
 * porting each cuelib card.
 */
object CardRegistry {
    private fun spec(
        id: String,
        category: String,
        text: Boolean,
    ): CardSpec =
        CardSpec(
            id = id,
            category = category,
            textSlots = if (text) listOf("text") else emptyList(),
        )

    val specs: List<CardSpec> = listOf(
        spec("bg/quiet-stage", "bg", text = false),
        spec("bg/gradient-drift", "bg", text = false),
        spec("camera/slow-push", "camera", text = false),
        spec("camera/slow-pull", "camera", text = false),
        spec("data/bar-rise", "data", text = true),
        spec("data/counter-roll", "data", text = true),
        spec("data/progress-ring", "data", text = true),
        spec("data/gauge-arc", "data", text = true),
        spec("data/slider-stat", "data", text = true),
        spec("data/compare-race", "data", text = true),
        spec("data/sparkline-metric", "data", text = true),
        spec("data/stat-card", "data", text = true),
        spec("data/step-line", "data", text = true),
        spec("data/unit-grid", "data", text = true),
        spec("emphasis/hand-circle", "emphasis", text = true),
        spec("emphasis/highlight-sweep", "emphasis", text = true),
        spec("emphasis/spotlight-dim", "emphasis", text = false),
        spec("emphasis/stamp-in", "emphasis", text = true),
        spec("emphasis/strike-swap", "emphasis", text = true),
        spec("host/corner-bubble", "host", text = true),
        spec("host/follow-cta", "host", text = true),
        spec("host/lower-third", "host", text = true),
        spec("host/side-panel", "host", text = true),
        spec("narrative/chat-play", "narrative", text = true),
        spec("narrative/definition-card", "narrative", text = true),
        spec("narrative/duel-split", "narrative", text = true),
        spec("narrative/list-pop", "narrative", text = true),
        spec("narrative/line-reveal", "narrative", text = true),
        spec("narrative/myth-switch", "narrative", text = true),
        spec("narrative/poll-chips", "narrative", text = true),
        spec("narrative/quiz-chips", "narrative", text = true),
        spec("text/banner-tip", "text", text = true),
        spec("text/impact-open", "text", text = true),
        spec("text/keyword-pop", "text", text = true),
        spec("text/quote-card", "text", text = true),
        spec("text/typewriter", "text", text = true),
        spec("text/word-rise", "text", text = true),
        spec("text/rotating-word", "text", text = true),
        spec("transition/black-slam", "transition", text = false),
        spec("transition/color-slam", "transition", text = false),
        spec("transition/shape-wipe", "transition", text = false),
        spec("transition/theme-flip", "transition", text = false),
        spec("transition/diagonal-wipe", "transition", text = false),
        spec("bg/radial-pulse", "bg", text = false),
        spec("bg/diagonal-stripes", "bg", text = false),
        spec("bg/dot-wave", "bg", text = false),
        spec("bg/vignette-breathe", "bg", text = false),
        spec("camera/pan-right", "camera", text = false),
        spec("camera/tilt-rise", "camera", text = false),
        spec("camera/focus-in", "camera", text = false),
        spec("camera/orbit-drift", "camera", text = false),
        spec("data/donut-split", "data", text = true),
        spec("data/thermometer", "data", text = true),
        spec("data/ring-ticks", "data", text = true),
        spec("data/area-fill", "data", text = true),
        spec("data/waveform-bars", "data", text = true),
        spec("emphasis/spotlight-ring", "emphasis", text = true),
        spec("emphasis/slash-reveal", "emphasis", text = true),
        spec("emphasis/bracket-focus", "emphasis", text = true),
        spec("emphasis/arrow-drop", "emphasis", text = true),
        spec("emphasis/magnet-words", "emphasis", text = true),
        spec("host/live-badge", "host", text = true),
        spec("host/ticker-strip", "host", text = true),
        spec("host/avatar-intro", "host", text = true),
        spec("host/qr-frame", "host", text = true),
        spec("host/chapter-tag", "host", text = true),
        spec("narrative/timeline-date", "narrative", text = true),
        spec("narrative/card-stack", "narrative", text = true),
        spec("narrative/number-sequence", "narrative", text = true),
        spec("narrative/big-question", "narrative", text = true),
        spec("narrative/checklist", "narrative", text = true),
        spec("text/karaoke-fill", "text", text = true),
        spec("text/outline-to-fill", "text", text = true),
        spec("text/slide-words", "text", text = true),
        spec("text/word-scramble", "text", text = true),
        spec("text/center-out", "text", text = true),
        spec("transition/blinds", "transition", text = false),
        spec("transition/circle-wipe", "transition", text = false),
        spec("transition/split-flip", "transition", text = false),
        spec("transition/fade-veil", "transition", text = false),
        spec("transition/flip-reveal", "transition", text = true),
        spec("text/depth-extrude", "text", text = true),
        spec("narrative/depth-stack", "narrative", text = true),
        spec("narrative/route-draw", "narrative", text = true),
        spec("emphasis/back-pop", "emphasis", text = true),
    )

    private val byId: Map<String, CardSpec> = specs.associateBy { it.id }

    fun find(id: String): CardSpec? = byId[id]

    fun validateScene(scene: Scene): List<String> = scene.cues.flatMap { validateCue(it) }

    fun validateCue(cue: SceneCue): List<String> {
        val errors = mutableListOf<String>()
        val onScreen = cue.onScreen
        if (onScreen == null) {
            errors += "cue ${cue.beatId}: no onScreen card"
        } else {
            val spec = find(onScreen)
            if (spec == null) {
                errors += "cue ${cue.beatId}: unknown card $onScreen"
            } else if (spec.textSlots.isNotEmpty() && cue.onText.isBlank()) {
                errors += "cue ${cue.beatId}: card $onScreen requires text"
            }
        }
        for (entry in cue.stack) {
            if (find(entry) == null) {
                errors += "cue ${cue.beatId}: unknown stack card $entry"
            }
        }
        return errors
    }
}
