package com.rotalex.videostudio.render

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp

/**
 * The `@Composable` renderer generated chunk sources call per frame:
 * resolves the cue containing [frameIndex] (first match wins, like the
 * engine's `SimpleSceneRenderer`) and draws its card layers through
 * [registry]. Frames outside every cue draw the quiet stage instead
 * of failing. Cards are pure functions of the cue and [palette] — no
 * clocks or infinite animations (§13.4 golden rule).
 *
 * Preset contract v2 (§4.1/§4.7): the renderer also computes one
 * [CueTiming] per frame (absolute timing beside the legacy legacy
 * `phase`, which keeps its exact formula) and passes it to dispatch.
 * Exit crossfade: when the previous cue's card declares an exit
 * window, it is drawn once more beneath the current cue, fading out
 * over that window; otherwise the layer list is exactly the legacy
 * one. Stack layers never exit-render.
 */
object SceneRenderer {
    /**
     * The ordered layers for [frameIndex]: the cue's main card first,
     * then one copied cue per stacked card (same beat/text, empty
     * nested stack). Empty outside every cue or when the cue has no
     * main card.
     */
    fun layers(
        scene: Scene,
        frameIndex: Int,
    ): List<SceneCue> {
        val cue = scene.cues.firstOrNull { frameIndex in it.startFrame..it.endFrame }
        return if (cue == null || cue.onScreen == null) {
            emptyList()
        } else {
            listOf(cue) +
                cue.stack.map { stacked ->
                    cue.copy(onScreen = stacked, stack = emptyList())
                }
        }
    }

    /**
     * Cue-local animation phase for [frameIndex]: 0 before/at the cue
     * start edge (first frame is 1/duration), 1 at the cue end frame,
     * 0 outside every cue or without a main card. Cards animate as
     * pure functions of this phase (§13.4 golden rule).
     */
    fun phaseAt(
        scene: Scene,
        frameIndex: Int,
    ): Float {
        val cue = scene.cues.firstOrNull { frameIndex in it.startFrame..it.endFrame }
        val total = cue?.let { (it.endFrame - it.startFrame + 1).toFloat() } ?: 0f
        return if (cue == null || cue.onScreen == null) {
            0f
        } else if (total <= 0f) {
            1f
        } else {
            ((frameIndex - cue.startFrame + 1).toFloat() / total).coerceIn(0f, 1f)
        }
    }

    /**
     * Absolute timing for [frameIndex] (§4.1): original cue bounds
     * (never chunk-clipped), plan fps, enter/exit progress from the
     * card's declared windows (legacy segment fallback when no enter
     * window, 0 exit progress when no exit window), continuity phase
     * across consecutive same-key cues, adjacent card ids. Outside
     * every cue this returns [CueTiming.Preview] at phase 0 — the
     * render path never reads timing there (quiet stage draws).
     */
    fun timingAt(
        scene: Scene,
        frameIndex: Int,
    ): CueTiming {
        val cueIndex = scene.cues.indexOfFirst { frameIndex in it.startFrame..it.endFrame }
        if (cueIndex < 0) {
            return CueTiming.Preview.copy(phase = 0f, frameIndex = frameIndex)
        }
        val cue = scene.cues[cueIndex]
        val fps = if (scene.fps > 0) scene.fps else DEFAULT_FPS
        val phase = phaseAt(scene, frameIndex)
        val durationS = (cue.endFrame - cue.startFrame + 1).toFloat() / fps.toFloat()
        val timeInCueS = (frameIndex - cue.startFrame + 1).toFloat() / fps.toFloat()
        val meta = CardRegistry.metadata[cue.onScreen] ?: CardMeta()
        val enterProgress =
            if (meta.enterWindowS > 0f) {
                Anim.clamp01(timeInCueS / meta.enterWindowS)
            } else {
                Anim.segment(phase, 0f, LEGACY_ENTER_END_PHASE)
            }
        val exitProgress =
            if (meta.exitWindowS > 0f) {
                Anim.clamp01((timeInCueS - (durationS - meta.exitWindowS)) / meta.exitWindowS)
            } else {
                0f
            }
        val continuityPhase =
            continuityPhaseAt(scene, cueIndex, frameIndex)
                ?: phase
        return CueTiming(
            phase = phase,
            frameIndex = frameIndex,
            cueStartFrame = cue.startFrame,
            cueEndFrame = cue.endFrame,
            fps = fps,
            enterProgress = enterProgress,
            exitProgress = exitProgress,
            continuityPhase = continuityPhase,
            previousCardId = scene.cues.getOrNull(cueIndex - 1)?.onScreen,
            nextCardId = scene.cues.getOrNull(cueIndex + 1)?.onScreen,
        )
    }

    private fun continuityPhaseAt(
        scene: Scene,
        cueIndex: Int,
        frameIndex: Int,
    ): Float? {
        val key = scene.cues[cueIndex].continuityKey
        if (key == null) {
            return null
        }
        var first = cueIndex
        while (first > 0 && scene.cues[first - 1].continuityKey == key) {
            first--
        }
        var last = cueIndex
        while (last < scene.cues.lastIndex && scene.cues[last + 1].continuityKey == key) {
            last++
        }
        val groupStart = scene.cues[first].startFrame
        val groupEnd = scene.cues[last].endFrame
        val total = (groupEnd - groupStart + 1).toFloat()
        return if (first == last || total <= 0f) {
            null
        } else {
            ((frameIndex - groupStart + 1).toFloat() / total).coerceIn(0f, 1f)
        }
    }

    @Composable
    fun render(
        scene: Scene,
        frameIndex: Int,
        registry: CardRegistry,
        palette: CardPalette? = null,
    ) {
        val resolved = palette ?: CardPalette.fromRoles(scene.themeRoles)
        val layers = layers(scene, frameIndex)
        if (layers.isEmpty()) {
            QuietStageCard(palette = resolved)
            return
        }
        val phase = phaseAt(scene, frameIndex)
        val timing = timingAt(scene, frameIndex)
        // Fixed stage size (270x480dp, the render design size):
        // card roots fillMaxSize and would otherwise measure at
        // infinite height inside scrollable parents (editor
        // preview) and crash.
        Box(modifier = Modifier.size(270.dp, 480.dp)) {
            ExitCrossfade(scene = scene, frameIndex = frameIndex, timing = timing) {
                registry.Card(
                    cue = it,
                    palette = resolved,
                    account = scene.account,
                    phase = phaseAt(scene, it.endFrame),
                    overlay = false,
                    timing = timingAt(scene, it.endFrame),
                )
            }
            layers.forEachIndexed { index, layer ->
                registry.Card(
                    cue = layer,
                    palette = resolved,
                    account = scene.account,
                    phase = phase,
                    overlay = index > 0,
                    timing = timing,
                )
            }
        }
    }

    /**
     * Draws the previous cue's main card once more, fading out over
     * its declared exit window, while the current cue is younger
     * than that window (§4.7). Alpha = `1 − clamp01(elapsedS /
     * exitWindowS)` where `elapsedS` is time into the current cue;
     * no previous card / no window / first cue draws nothing.
     */
    @Composable
    private fun ExitCrossfade(
        scene: Scene,
        frameIndex: Int,
        timing: CueTiming,
        previousCard: @Composable (SceneCue) -> Unit,
    ) {
        val cueIndex = scene.cues.indexOfFirst { frameIndex in it.startFrame..it.endFrame }
        val previous = if (cueIndex > 0) scene.cues[cueIndex - 1] else null
        val exitWindowS = previous?.let { CardRegistry.metadata[it.onScreen]?.exitWindowS } ?: 0f
        if (previous != null && exitWindowS > 0f) {
            val fraction = Anim.clamp01(timing.timeInCueS / exitWindowS)
            if (fraction < 1f) {
                Box(modifier = Modifier.alpha(1f - fraction)) {
                    previousCard(previous.copy(stack = emptyList()))
                }
            }
        }
    }

    private const val DEFAULT_FPS: Int = 30
    private const val LEGACY_ENTER_END_PHASE: Float = 0.25f
}
