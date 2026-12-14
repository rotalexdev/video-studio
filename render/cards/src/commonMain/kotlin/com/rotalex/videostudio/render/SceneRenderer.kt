package com.rotalex.videostudio.render

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The `@Composable` renderer generated chunk sources call per frame:
 * resolves the cue containing [frameIndex] (first match wins, like the
 * engine's `SimpleSceneRenderer`) and draws its card layers through
 * [registry]. Frames outside every cue draw the quiet stage instead
 * of failing. Cards are pure functions of the cue and [palette] — no
 * clocks or infinite animations (§13.4 golden rule).
 */
object SceneRenderer {

    /**
     * The ordered layers for [frameIndex]: the cue's main card first,
     * then one copied cue per stacked card (same beat/text, empty
     * nested stack). Empty outside every cue or when the cue has no
     * main card.
     */
    fun layers(scene: Scene, frameIndex: Int): List<SceneCue> {
        val cue = scene.cues.firstOrNull { frameIndex in it.startFrame..it.endFrame }
            ?: return emptyList()
        if (cue.onScreen == null) return emptyList()
        return listOf(cue) + cue.stack.map { stacked ->
            cue.copy(onScreen = stacked, stack = emptyList())
        }
    }

    /**
     * Cue-local animation phase for [frameIndex]: 0 before/at the cue
     * start edge (first frame is 1/duration), 1 at the cue end frame,
     * 0 outside every cue or without a main card. Cards animate as
     * pure functions of this phase (§13.4 golden rule).
     */
    fun phaseAt(scene: Scene, frameIndex: Int): Float {
        val cue = scene.cues.firstOrNull { frameIndex in it.startFrame..it.endFrame }
            ?: return 0f
        if (cue.onScreen == null) return 0f
        val total = (cue.endFrame - cue.startFrame + 1).toFloat()
        if (total <= 0f) return 1f
        return ((frameIndex - cue.startFrame + 1).toFloat() / total).coerceIn(0f, 1f)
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
        // Fixed stage size (270x480dp, the render design size):
        // card roots fillMaxSize and would otherwise measure at
        // infinite height inside scrollable parents (editor
        // preview) and crash.
        Box(modifier = Modifier.size(270.dp, 480.dp)) {
            layers.forEachIndexed { index, layer ->
                registry.Card(
                    cue = layer,
                    palette = resolved,
                    account = scene.account,
                    phase = phase,
                    overlay = index > 0,
                )
            }
        }
    }
}
