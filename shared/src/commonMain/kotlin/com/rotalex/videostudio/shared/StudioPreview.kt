package com.rotalex.videostudio.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.rotalex.videostudio.core.domain.ThemeTokens
import com.rotalex.videostudio.render.CardRegistry
import com.rotalex.videostudio.render.Scene
import com.rotalex.videostudio.render.SceneCue as RenderSceneCue
import com.rotalex.videostudio.render.SceneRenderer

/**
 * The dark-scheme roles embedded in generated render scenes, in
 * canonical order (mirrors `FramesGenerator.PALETTE_ROLES` in
 * `:core:engine`, which stays JVM-only).
 */
val PaletteRoles: List<String> = listOf(
    "surface",
    "on-surface",
    "on-surface-variant",
    "primary",
    "on-primary",
    "surface-container-high",
)

/** Dark-scheme palette subset of a token pack, in canonical order. */
fun paletteRolesFromTokens(tokens: ThemeTokens): Map<String, String> =
    PaletteRoles.mapNotNull { role ->
        tokens.color(role, dark = true)?.let { role to it }
    }.toMap()

/** Resolves the bundled theme account for a project account id. */
fun themeAccountFor(account: String?, bundled: List<String>): String =
    if (account != null && account in bundled) account else bundled.first()

/**
 * Maps shared editor state to the cards `Scene` the native
 * renderer draws. Domain cues and render cues are distinct types
 * with identical fields; the mapping is explicit.
 */
fun sceneFromState(
    state: StudioState,
    themeAccount: String,
    themeRoles: Map<String, String>,
): Scene {
    val project = state.project
    return Scene(
        slug = project?.id.orEmpty(),
        account = project?.account.orEmpty(),
        themeAccount = themeAccount,
        themeRoles = themeRoles,
        cues = project?.cues.orEmpty().map { cue ->
            RenderSceneCue(
                beatId = cue.beatId,
                onScreen = cue.onScreen,
                onText = cue.onText,
                stack = cue.stack,
                startFrame = cue.startFrame,
                endFrame = cue.endFrame,
            )
        },
    )
}

/**
 * The live frame preview shared by every CMP client: a
 * 270x480dp stage (the render preview size) drawing the current
 * playhead frame through the native Compose cards.
 */
@Composable
fun StudioPreview(
    state: StudioState,
    themeAccount: String,
    themeRoles: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    val scene = sceneFromState(state, themeAccount, themeRoles)
    Box(
        modifier = modifier
            .size(270.dp, 480.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .background(Color.White),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = state.zoom,
                    scaleY = state.zoom,
                ),
        ) {
            SceneRenderer.render(
                scene = scene,
                frameIndex = state.playheadFrame,
                registry = CardRegistry,
            )
        }
    }
}
