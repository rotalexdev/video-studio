package com.rotalex.videostudio.shared

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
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

/**
 * Layout height in dp of the zoomed stage pane for a given editor
 * zoom: the 480dp design height scaled by zoom (clamped to the
 * editor zoom range). The pane measures to this explicit height —
 * never to the scaled child's — so a zoomed stage cannot forward
 * unbounded height into the scroll column.
 */
internal fun stageHeightDp(zoom: Float): Float = STAGE_DESIGN_HEIGHT_DP * zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)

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
    // Fixed stage at the 270x480dp design size, measured at
    // exactly that size. No scaling layer and no fillMaxSize
    // anywhere in this subtree: inside the editor scroll
    // column they forward unbounded height into the cards
    // and crash measure (proven on Android logcat + desktop
    // render test). Visual zoom lives outside this subtree in
    // ZoomedStagePreview: a draw-only graphicsLayer around a
    // fixed-size stage inside an explicitly sized pane.
    Box(
        modifier =
            modifier
                .size(STAGE_DESIGN_WIDTH_DP.dp, STAGE_DESIGN_HEIGHT_DP.dp)
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .background(Color.White),
    ) {
        Box(
            modifier =
                Modifier.size(STAGE_DESIGN_WIDTH_DP.dp, STAGE_DESIGN_HEIGHT_DP.dp),
        ) {
            SceneRenderer.render(
                scene = scene,
                frameIndex = state.playheadFrame,
                registry = CardRegistry,
            )
        }
        if (zones != null) {
            SafeZonesOverlay(platform = state.platform, zones = zones)
        }
    }
}

/**
 * The stage pane with visual zoom applied. The pane has an
 * explicit height ([stageHeightDp]) and the preview inside is
 * measured at its fixed 270x480dp design size; zoom scales only
 * the drawing via a draw-only [graphicsLayer], so measure never
 * sees scaled sizes and the scroll column stays bounded. The
 * scaled stage is centered and clipped to the pane: at high
 * zoom on narrow windows the edges crop until the user zooms
 * back out.
 */
@Composable
fun ZoomedStagePreview(
    state: StudioState,
    themeAccount: String,
    themeRoles: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    val zoom = state.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .fillMaxWidth()
                .height(stageHeightDp(zoom).dp)
                .clipToBounds(),
    ) {
        Box(
            Modifier.graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                transformOrigin = TransformOrigin.Center
            },
        ) {
            StudioPreview(
                state = state,
                themeAccount = themeAccount,
                themeRoles = themeRoles,
            )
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
