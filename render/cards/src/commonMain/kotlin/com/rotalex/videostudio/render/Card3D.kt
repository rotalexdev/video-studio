package com.rotalex.videostudio.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val FLIP_START_PHASE: Float = 0.15f
private const val FLIP_END_PHASE: Float = 0.9f

/** Flip window in absolute seconds; at a 1s cue these are exactly the legacy phase fractions. */
private const val FLIP_START_S: Float = 0.15f
private const val FLIP_END_S: Float = 0.9f

/**
 * Phase fractions for the flip window at [durationS]: the same
 * absolute 0.15s..0.9s window at any cue length, reproducing the
 * legacy fractions exactly at durationS = 1. Very short cues
 * (window would clamp empty) fall back to the legacy fractions.
 */
internal fun flipWindowFractions(durationS: Float): Pair<Float, Float> {
    if (durationS <= 0f) {
        return FLIP_START_PHASE to FLIP_END_PHASE
    }
    val start = (FLIP_START_S / durationS).coerceIn(0f, 1f)
    val end = (FLIP_END_S / durationS).coerceIn(0f, 1f)
    return if (end > start) start to end else FLIP_START_PHASE to FLIP_END_PHASE
}

private const val EXTRUDE_START_PHASE: Float = 0.1f
private const val EXTRUDE_END_PHASE: Float = 0.85f
private const val EXTRUDE_DEPTHS: Int = 5
private const val STACK_MAX_CARDS: Int = 3
private const val STACK_STAGGER: Float = 0.18f
private const val STACK_FAN_SPAN: Float = 0.55f
private const val STACK_TILT_DEGREES: Float = 14f
private const val STACK_RISE_PX_PER_LAYER: Float = 20f
private const val STACK_SHRINK_PER_LAYER: Float = 0.045f

/**
 * Shared 2.5D camera for card layers: one camera distance for the
 * whole registry (see the global card-3d-motion skill). Draw-only transform:
 * layout measure never sees rotation or perspective.
 */
internal fun Modifier.cardPerspective(
    tiltX: Float = 0f,
    tiltY: Float = 0f,
): Modifier =
    graphicsLayer {
        rotationX = tiltX
        rotationY = tiltY
        cameraDistance = 12.dp.toPx()
    }

@Suppress("LongParameterList") // §4.5 timing opt-in parameter
@Composable
fun FlipRevealCard(
    frontLabel: String,
    backValue: String,
    backLabel: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    timing: CueTiming = CueTiming.Preview,
) {
    val (flipStart, flipEnd) = flipWindowFractions(timing.durationS)
    val angle = Anim.flipAngle(phase, flipStart, flipEnd)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(190.dp, 260.dp).cardPerspective(tiltY = angle),
            contentAlignment = Alignment.Center,
        ) {
            if (Anim.facingFront(angle)) {
                FlipFrontFace(label = frontLabel, palette = palette)
            } else {
                FlipBackFace(value = backValue, label = backLabel, palette = palette)
            }
        }
    }
}

@Composable
private fun FlipFrontFace(
    label: String,
    palette: CardPalette,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .border(3.dp, palette.accent, RoundedCornerShape(18.dp))
                .background(palette.panel, RoundedCornerShape(18.dp))
                .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label.uppercase(),
            color = palette.muted,
            fontSize = 21.sp,
            lineHeight = 27.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FlipBackFace(
    value: String,
    label: String,
    palette: CardPalette,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .cardPerspective(tiltY = 180f)
                .background(palette.accent, RoundedCornerShape(18.dp))
                .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = value,
                color = palette.onAccent,
                fontSize = 52.sp,
                lineHeight = 56.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = label.uppercase(),
                color = palette.onAccent.copy(alpha = 0.75f),
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun DepthExtrudeCard(
    word: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val grow = Anim.eased(phase, EXTRUDE_START_PHASE, EXTRUDE_END_PHASE)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            for (depth in EXTRUDE_DEPTHS downTo 1) {
                Text(
                    text = word.uppercase(),
                    color = palette.muted.copy(alpha = 0.62f - depth * 0.09f),
                    fontSize = 34.sp,
                    lineHeight = 46.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(start = (depth * 1.7f * grow).dp, top = (depth * 1.7f * grow).dp),
                )
            }
            Text(
                text = word.uppercase(),
                color = palette.accent,
                fontSize = 34.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun DepthStackCard(
    lines: List<String>,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val entries = lines.ifEmpty { listOf("Registro", "Análisis", "Acción") }.take(STACK_MAX_CARDS)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(210.dp, 170.dp), contentAlignment = Alignment.Center) {
            for (index in entries.lastIndex downTo 0) {
                val fan = Anim.eased(phase, index * STACK_STAGGER, index * STACK_STAGGER + STACK_FAN_SPAN)
                val isTop = index == 0
                Box(
                    modifier =
                        Modifier
                            .size(200.dp, 120.dp)
                            .graphicsLayer {
                                rotationX = STACK_TILT_DEGREES * (1f - fan)
                                cameraDistance = 12.dp.toPx()
                                translationY = -index * STACK_RISE_PX_PER_LAYER * fan
                                scaleX = 1f - index * STACK_SHRINK_PER_LAYER * fan
                                scaleY = 1f - index * STACK_SHRINK_PER_LAYER * fan
                            }.background(if (isTop) palette.accent else palette.panel, RoundedCornerShape(16.dp))
                            .border(2.dp, if (isTop) palette.accent else palette.muted, RoundedCornerShape(16.dp))
                            .padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isTop) {
                        Text(
                            text = entries[index].uppercase(),
                            color = palette.onAccent,
                            fontSize = 22.sp,
                            lineHeight = 27.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Draws the first [progress] fraction of the polyline [points]
 * (normalized 0..1 coordinates scaled to the canvas size).
 */
@Composable
fun DrawPathProgress(
    points: List<Offset>,
    progress: Float,
    color: Color,
    strokeWidth: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val scaled = points.map { Offset(it.x * size.width, it.y * size.height) }
        drawPath(
            path = partialPath(scaled, progress),
            color = color,
            style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round),
        )
    }
}
