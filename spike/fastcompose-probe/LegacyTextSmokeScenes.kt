package com.rotalex.videostudio.render

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

private fun legacyScene(
    beatId: String,
    onScreen: String,
    onText: String,
): Scene =
    Scene(
        slug = "legacy-smoke",
        account = "demo",
        themeAccount = "demo",
        cues = listOf(
            SceneCue(
                beatId = beatId,
                onScreen = onScreen,
                onText = onText,
                stack = emptyList(),
                startFrame = 0,
                endFrame = 29,
            ),
        ),
    )

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun LegacyBarLabel() {
    SceneRenderer.render(
        scene = legacyScene("bars", "data/bar-rise", "20, 40|params:label=LEGACY GASTO"),
        frameIndex = 29,
        registry = CardRegistry,
        palette = CardPalette.Default,
    )
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun LegacyRingLabel() {
    SceneRenderer.render(
        scene = legacyScene("ring", "data/progress-ring", "42% sueldo|params:label=LEGACY LABEL"),
        frameIndex = 29,
        registry = CardRegistry,
        palette = CardPalette.Default,
    )
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun LegacyPollTitle() {
    SceneRenderer.render(
        scene =
            legacyScene(
                "poll",
                "narrative/poll-chips",
                "old question|Delivery: 68|Food: 32|params:title=LEGACY TITLE",
            ),
        frameIndex = 29,
        registry = CardRegistry,
        palette = CardPalette.Default,
    )
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun LegacyKeywordContext() {
    SceneRenderer.render(
        scene =
            legacyScene(
                "kw",
                "text/keyword-pop",
                "El 92% se evapora hoy|params:keyword=fuga;context=LEGACY CONTEXT TEXT",
            ),
        frameIndex = 29,
        registry = CardRegistry,
        palette = CardPalette.Default,
    )
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun LegacyFlipBack() {
    SceneRenderer.render(
        scene = legacyScene("flip", "transition/flip-reveal", "front words here|params:back=55%"),
        frameIndex = 29,
        registry = CardRegistry,
        palette = CardPalette.Default,
    )
}
