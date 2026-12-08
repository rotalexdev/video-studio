package com.rotalex.videostudio.render

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
        Box(modifier = Modifier.fillMaxSize()) {
            layers.forEach { layer ->
                registry.Card(cue = layer, palette = resolved, account = scene.account)
            }
        }
    }
}
