package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.CardSpec
import com.rotalex.videostudio.core.domain.RenderedFrame
import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue

/**
 * Resolves one frame index of a [Scene] to what is on screen.
 */
fun interface SceneRenderer {
    fun renderFrame(
        scene: Scene,
        frameIndex: Int,
    ): RenderedFrame
}

/**
 * Pure [SceneRenderer]: the first cue whose frame range contains the
 * index wins; frames outside every cue resolve to no beat/card.
 */
object SimpleSceneRenderer : SceneRenderer {
    override fun renderFrame(
        scene: Scene,
        frameIndex: Int,
    ): RenderedFrame {
        val cue =
            scene.cues.firstOrNull { frameIndex in it.startFrame..it.endFrame }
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
 * The 86-card registry (PLAN §13.9 categories and ids plus the
 * clean-motion additions: gradient drift/pull, gauge, race, stamp,
 * rotating word, line reveal and diagonal wipe, the 37-card
 * expansion across every category, and the 2.5D proof cards:
 * flip reveal, depth extrude and depth stack, plus route-draw
 * and back-pop from the motion-system primitives, plus flow-field).
 *
 * `textSlots` marks which cards consume on-screen text today; detailed
 * per-card parameters are refined by the card implementation units
 * porting each cuelib card.
 */
object CardRegistry {
    val specs: List<CardSpec> = CARD_SPECS

    private val byId: Map<String, CardSpec> = specs.associateBy { it.id }

    fun find(id: String): CardSpec? = byId[id]

    fun validateScene(scene: Scene): List<String> =
        validateSceneStructured(scene)
            .filter { it.severity == Severity.ERROR }
            .map { it.message }

    fun validateCue(cue: SceneCue): List<String> =
        validateCueStructured(cue)
            .filter { it.severity == Severity.ERROR }
            .map { it.message }

    /** Structured validation of a whole scene, with planned cue durations. */
    fun validateSceneStructured(scene: Scene): List<ValidationIssue> = CueValidator.validateSceneStructured(scene)

    /** Structured validation of one cue; see [CueValidator]. */
    fun validateCueStructured(
        cue: SceneCue,
        durationS: Double? = null,
    ): List<ValidationIssue> = CueValidator.validateCueStructured(cue, durationS)
}
