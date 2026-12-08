package com.rotalex.videostudio.render

import androidx.compose.runtime.Composable

/**
 * The `@Composable` renderer generated chunk sources call per frame:
 * resolves the cue containing [frameIndex] (first match wins, like the
 * engine's `SimpleSceneRenderer`) and draws its card through
 * [registry]. Frames outside every cue draw the quiet stage instead
 * of failing. Cards are pure functions of the cue and [palette] — no
 * clocks or infinite animations (§13.4 golden rule).
 */
object SceneRenderer {

    @Composable
    fun render(
        scene: Scene,
        frameIndex: Int,
        registry: CardRegistry,
        palette: CardPalette? = null,
    ) {
        val resolved = palette ?: CardPalette.fromRoles(scene.themeRoles)
        val cue = scene.cues.firstOrNull { frameIndex in it.startFrame..it.endFrame }
        if (cue == null || cue.onScreen == null) {
            QuietStageCard(palette = resolved)
            return
        }
        registry.Card(cue = cue, palette = resolved, account = scene.account)
    }
}
