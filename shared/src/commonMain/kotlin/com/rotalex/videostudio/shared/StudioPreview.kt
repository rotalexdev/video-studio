package com.rotalex.videostudio.shared

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.rotalex.videostudio.core.domain.ThemeTokens
import com.rotalex.videostudio.render.CardRegistry
import com.rotalex.videostudio.render.Scene
import com.rotalex.videostudio.render.SceneCue as RenderSceneCue
import com.rotalex.videostudio.render.SceneRenderer

private const val STAGE_DESIGN_WIDTH_DP: Float = 270f
private const val STAGE_DESIGN_HEIGHT_DP: Float = 480f
internal const val STAGE_ASPECT_RATIO: Float = 9f / 16f
private const val PREVIEW_FALLBACK_WIDTH_DP: Int = 360
private const val MIN_FIT_SCALE: Float = 0.1f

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
 * playhead frame through the native Compose cards, scaled to
 * fit the width it is given (capped) so it stays legible at
 * every window size.
 */
@Composable
fun StudioPreview(
    state: StudioState,
    themeAccount: String,
    themeRoles: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    val scene = sceneFromState(state, themeAccount, themeRoles)
    val zones = PLATFORM_ZONES[state.platform]
    // The stage renders at its native 270x480dp design size and is
    // scaled to fit the available width (capped at 400dp wide) so
    // the preview is usable from phones to desktop windows instead
    // of a fixed postage stamp. User zoom multiplies the fit scale.
    BoxWithConstraints(modifier = modifier) {
        val availableWidth = if (maxWidth.value.isFinite()) maxWidth else PREVIEW_FALLBACK_WIDTH_DP.dp
        val targetWidth = minOf(availableWidth, PREVIEW_MAX_WIDTH_DP.dp)
        val fitScale = (targetWidth.value / STAGE_DESIGN_WIDTH_DP).coerceAtLeast(MIN_FIT_SCALE)
        Box(
            modifier = Modifier
                .width(targetWidth)
                .aspectRatio(STAGE_ASPECT_RATIO)
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .background(Color.White),
        ) {
            // Fixed-size content (never fillMaxSize): inside a
            // scrollable column a fill-sized child of the scaled
            // layer is measured with infinite height and crashes
            // (proven on Android logcat + desktop render test).
            Box(
                modifier = Modifier
                    .size(STAGE_DESIGN_WIDTH_DP.dp, STAGE_DESIGN_HEIGHT_DP.dp)
                    .align(Alignment.Center)
                    .graphicsLayer(
                        scaleX = fitScale * state.zoom,
                        scaleY = fitScale * state.zoom,
                    ),
            ) {
                Box(
                    modifier = Modifier.size(STAGE_DESIGN_WIDTH_DP.dp, STAGE_DESIGN_HEIGHT_DP.dp),
                ) {
                    SceneRenderer.render(
                        scene = scene,
                        frameIndex = state.playheadFrame,
                        registry = CardRegistry,
                    )
                }
            }
            if (zones != null) {
                SafeZonesOverlay(platform = state.platform, zones = zones)
            }
        }
    }
}

/**
 * The platform blocked-zone overlay (legacy T20): translucent
 * bands over the stage edges. Purely visual — it draws after
 * the card and never intercepts input.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.SafeZonesOverlay(platform: String, zones: SafeZones) {
    val blocked = Color.Red.copy(alpha = 0.25f)
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(
            color = blocked,
            topLeft = Offset(0f, 0f),
            size = Size(w, h * zones.topPct.toFloat() / 100f),
        )
        drawRect(
            color = blocked,
            topLeft = Offset(0f, h * (1f - zones.bottomPct.toFloat() / 100f)),
            size = Size(w, h * zones.bottomPct.toFloat() / 100f),
        )
        if (zones.rightPct > 0.0) {
            drawRect(
                color = blocked,
                topLeft = Offset(w * (1f - zones.rightPct.toFloat() / 100f), 0f),
                size = Size(w * zones.rightPct.toFloat() / 100f, h),
            )
        }
        if (zones.leftPct > 0.0) {
            drawRect(
                color = blocked,
                topLeft = Offset(0f, 0f),
                size = Size(w * zones.leftPct.toFloat() / 100f, h),
            )
        }
    }
    Text(
        text = safeZonesLabel(platform, widthPx = 1080, heightPx = 1920),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(4.dp),
    )
}
