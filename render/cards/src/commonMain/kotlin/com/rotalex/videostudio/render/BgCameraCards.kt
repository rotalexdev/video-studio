@file:Suppress("TooManyFunctions")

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun RadialPulseCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.width * 0.46f
            for (index in 0..2) {
                val progress = Anim.segment(phase, index * 0.22f, index * 0.22f + 0.78f)
                drawCircle(
                    color = palette.accent.copy(alpha = (1f - progress) * 0.55f),
                    radius = maxRadius * progress,
                    center = center,
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
            drawCircle(color = palette.accent, radius = 7.dp.toPx(), center = center)
        }
    }
}

@Composable
fun DiagonalStripesCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val spacing = 38.dp.toPx()
            val slant = size.height * 0.32f
            val offset = (Anim.clamp01(phase) * spacing) % spacing
            var x = -size.height * 0.4f + offset - spacing
            while (x < size.width + spacing) {
                drawLine(
                    color = palette.muted.copy(alpha = 0.16f),
                    start = Offset(x, size.height),
                    end = Offset(x + slant, 0f),
                    strokeWidth = 11.dp.toPx(),
                )
                x += spacing
            }
        }
    }
}

@Composable
fun DotWaveCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cols = 6
            val rows = 10
            val cellW = size.width / cols
            val cellH = size.height / rows
            for (row in 0 until rows) {
                for (col in 0 until cols) {
                    val wave = 0.5f + 0.5f * sin(phase * 6.283f - (col + row) * 0.55f)
                    val radius = (3f + 5f * wave).dp.toPx()
                    val center = Offset(cellW * (col + 0.5f), cellH * (row + 0.5f))
                    val color = if (row == rows / 2) palette.accent else palette.muted
                    drawCircle(color = color.copy(alpha = 0.35f + 0.5f * wave), radius = radius, center = center)
                }
            }
        }
    }
}

@Composable
fun VignetteBreatheCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val breathe = Anim.eased(phase, 0f, 1f)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.width * (0.38f + 0.16f * breathe)
            val brush = Brush.radialGradient(
                colors =
                    listOf(
                        palette.accent.copy(alpha = 0f),
                        palette.bg.copy(alpha = 0.92f),
                    ),
                center = Offset(size.width / 2f, size.height / 2f),
                radius = radius * 1.9f,
            )
            drawRect(brush = brush)
            drawCircle(
                color = palette.accent.copy(alpha = 0.25f + 0.3f * breathe),
                radius = radius * 0.3f,
                center = Offset(size.width / 2f, size.height / 2f),
            )
        }
    }
}

@Composable
fun PanRightCard(value: String, label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val enter = Anim.eased(phase, 0f, 0.8f)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg).padding(24.dp)) {
        Box(
            modifier = Modifier.fillMaxSize().border(3.dp, palette.accent, RoundedCornerShape(24.dp)).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    translationX = (1f - enter) * -56.dp.toPx()
                    alpha = enter
                },
            ) {
                Text(
                    text = value,
                    color = palette.accent,
                    fontSize = 54.sp,
                    lineHeight = 60.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = label.uppercase(),
                    color = palette.muted,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun TiltRiseCard(value: String, label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val settle = Anim.eased(phase, 0f, 0.85f)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg).padding(24.dp)) {
        Box(
            modifier = Modifier.fillMaxSize().border(3.dp, palette.accent, RoundedCornerShape(24.dp)).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    rotationZ = -2.5f * (1f - settle)
                    translationY = (1f - settle) * 26.dp.toPx()
                    alpha = Anim.segment(phase, 0f, 0.5f)
                },
            ) {
                Text(
                    text = value,
                    color = palette.accent,
                    fontSize = 54.sp,
                    lineHeight = 60.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = label.uppercase(),
                    color = palette.muted,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun FocusInCard(value: String, label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val focus = Anim.eased(phase, 0f, 0.75f)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg).padding(24.dp)) {
        Box(
            modifier = Modifier.fillMaxSize().border(3.dp, palette.accent, RoundedCornerShape(24.dp)).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    scaleX = 0.9f + 0.1f * focus
                    scaleY = 0.9f + 0.1f * focus
                    alpha = 0.35f + 0.65f * focus
                },
            ) {
                Text(
                    text = value,
                    color = palette.accent,
                    fontSize = 54.sp,
                    lineHeight = 60.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = label.uppercase(),
                    color = palette.muted,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun OrbitDriftCard(value: String, label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val angle = Anim.clamp01(phase) * 3.14159f
    Box(modifier = Modifier.fillMaxSize().background(palette.bg).padding(24.dp)) {
        Box(
            modifier = Modifier.fillMaxSize().border(3.dp, palette.accent, RoundedCornerShape(24.dp)).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    translationX = sin(angle) * 18.dp.toPx()
                    translationY = (1f - cos(angle)) * -10.dp.toPx()
                },
            ) {
                Text(
                    text = value,
                    color = palette.accent,
                    fontSize = 54.sp,
                    lineHeight = 60.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = label.uppercase(),
                    color = palette.muted,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Suppress("FunctionNaming", "ktlint:standard:function-naming", "LongMethod")
@Composable
fun FlowFieldCard(
    params: FlowFieldParams,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val density = params.density.coerceIn(0, FlowField.MAX_PARTICLES)
    val step = FlowField.stepsAt(phase)
    val table = Noise.permTable(params.seed)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = FlowField.STROKE_DP.dp.toPx()
            val headRadius = FlowField.HEAD_RADIUS_DP.dp.toPx()
            val accentSegments = mutableListOf<Color>()
            val mutedSegments = mutableListOf<Color>()
            var cacheSegment = 0
            while (cacheSegment < FlowField.TRAIL_SEGMENTS) {
                val fraction = (cacheSegment + 1).toFloat() / FlowField.TRAIL_SEGMENTS.toFloat()
                val segmentAlpha = FlowField.TRAIL_ALPHA_MIN + FlowField.TRAIL_ALPHA_SPAN * fraction
                accentSegments += palette.accent.copy(alpha = segmentAlpha)
                mutedSegments += palette.muted.copy(alpha = segmentAlpha)
                cacheSegment++
            }
            val accentHead = palette.accent.copy(alpha = FlowField.HEAD_ALPHA)
            val mutedHead = palette.muted.copy(alpha = FlowField.HEAD_ALPHA)
            var index = 0
            while (index < density) {
                val trail = FlowField.trailAt(params.seed, table, index, params.scale, params.speed, step)
                val color = if (trail.useAccent) palette.accent else palette.muted
                val fullFade = trail.fadeIn >= 1f
                val points = trail.points
                val count = points.size / 2
                var segment = 0
                while (segment < count - 1) {
                    val fraction = (segment + 1).toFloat() / FlowField.TRAIL_SEGMENTS.toFloat()
                    val alpha =
                        (FlowField.TRAIL_ALPHA_MIN + FlowField.TRAIL_ALPHA_SPAN * fraction) * trail.fadeIn
                    val current = segment * 2
                    val next = current + 2
                    val segmentColor =
                        if (fullFade) {
                            if (trail.useAccent) accentSegments[segment] else mutedSegments[segment]
                        } else {
                            color.copy(alpha = alpha)
                        }
                    drawLine(
                        color = segmentColor,
                        start = Offset(points[current] * size.width, points[current + 1] * size.height),
                        end = Offset(points[next] * size.width, points[next + 1] * size.height),
                        strokeWidth = strokeWidth,
                    )
                    segment++
                }
                val headIndex = (count - 1) * 2
                val headColor =
                    if (fullFade) {
                        if (trail.useAccent) accentHead else mutedHead
                    } else {
                        color.copy(alpha = FlowField.HEAD_ALPHA * trail.fadeIn)
                    }
                drawCircle(
                    color = headColor,
                    radius = headRadius,
                    center = Offset(points[headIndex] * size.width, points[headIndex + 1] * size.height),
                )
                index++
            }
        }
    }
}

@Suppress("FunctionNaming", "ktlint:standard:function-naming")
@Composable
fun LiquidWavesCard(
    params: LiquidParams,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val layers = params.layers.coerceIn(1, LiquidWaves.MAX_LAYERS)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            var layer = 0
            while (layer < layers) {
                val points = LiquidWaves.layerPoints(params, layer, phase)
                val alphaFraction = if (layers <= 1) 1f else layer.toFloat() / (layers - 1).toFloat()
                val alpha =
                    LiquidWaves.BACK_ALPHA + (LiquidWaves.FRONT_ALPHA - LiquidWaves.BACK_ALPHA) * alphaFraction
                val path = Path()
                path.moveTo(0f, size.height)
                var index = 0
                while (index < points.size) {
                    path.lineTo(points[index] * size.width, points[index + 1] * size.height)
                    index += 2
                }
                path.lineTo(size.width, size.height)
                path.close()
                drawPath(path = path, color = palette.accent.copy(alpha = alpha))
                layer++
            }
        }
    }
}

@Suppress("FunctionNaming", "ktlint:standard:function-naming")
@Composable
fun ParallaxMotesCard(
    params: ParallaxParams,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val layers = params.layers.coerceIn(1, ParallaxMotes.MAX_LAYERS)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            var layer = 0
            while (layer < layers) {
                val points = ParallaxMotes.layerPoints(params, layer, phase)
                val alphaFraction = if (layers <= 1) 1f else layer.toFloat() / (layers - 1).toFloat()
                val topAlpha =
                    ParallaxMotes.BACK_ALPHA + (ParallaxMotes.FRONT_ALPHA - ParallaxMotes.BACK_ALPHA) * alphaFraction
                val role = if (layer < layers - 1) palette.muted else palette.accent
                val brush =
                    Brush.verticalGradient(
                        colors = listOf(role.copy(alpha = topAlpha), palette.panel),
                        startY = 0f,
                        endY = size.height,
                    )
                val path = Path()
                path.moveTo(0f, size.height)
                var index = 0
                while (index < points.size) {
                    path.lineTo(points[index] * size.width, points[index + 1] * size.height)
                    index += 2
                }
                path.lineTo(size.width, size.height)
                path.close()
                drawPath(path = path, brush = brush)
                layer++
            }
            for (mote in ParallaxMotes.motes(params, phase)) {
                drawCircle(
                    color = palette.accent.copy(alpha = mote.alpha),
                    radius = mote.radiusDp.dp.toPx(),
                    center = Offset(mote.x * size.width, mote.y * size.height),
                )
            }
        }
    }
}

@Suppress("FunctionNaming", "ktlint:standard:function-naming")
@Composable
fun GenerativePatternCard(
    params: GenerativeParams,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val marks = GenerativePattern.marks(params, phase)
    val alpha =
        if (params.mode == GenerativeMode.HALFTONE) GenerativePattern.DOT_ALPHA else GenerativePattern.LINE_ALPHA
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (params.mode == GenerativeMode.HALFTONE) {
                var index = 0
                while (index < marks.size) {
                    drawCircle(
                        color = palette.accent.copy(alpha = alpha),
                        radius = marks[index + 2].dp.toPx(),
                        center = Offset(marks[index] * size.width, marks[index + 1] * size.height),
                    )
                    index += GenerativePattern.DOT_COMPONENTS
                }
            } else {
                val strokeWidth = GenerativePattern.LINE_WIDTH_DP.dp.toPx()
                var index = 0
                while (index < marks.size) {
                    val next = index + GenerativePattern.LINE_COMPONENTS
                    drawLine(
                        color = palette.accent.copy(alpha = alpha),
                        start = Offset(marks[index] * size.width, marks[index + 1] * size.height),
                        end =
                            Offset(
                                marks[index + GenerativePattern.LINE_END_OFFSET] * size.width,
                                marks[index + GenerativePattern.LINE_END_OFFSET + 1] * size.height,
                            ),
                        strokeWidth = strokeWidth,
                    )
                    index = next
                }
            }
        }
    }
}

@Suppress("FunctionNaming", "ktlint:standard:function-naming")
@Composable
fun MetaballsCard(
    params: MetaballsParams,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val contourData = Metaballs.contourData(params, phase)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val brush =
                Brush.verticalGradient(
                    colors = listOf(palette.accent.copy(alpha = Metaballs.FILL_ALPHA_TOP), palette.panel),
                    startY = 0f,
                    endY = size.height,
                )
            val path = Path()
            var contourIndex = 0
            while (contourIndex < contourData.counts.size) {
                val offset = contourData.offsets[contourIndex]
                val count = contourData.counts[contourIndex]
                if (count >= GenerativePattern.LINE_COMPONENTS) {
                    val end = offset + count
                    path.moveTo(contourData.points[offset] * size.width, contourData.points[offset + 1] * size.height)
                    var index = offset + Metaballs.FIRST_POINT_INDEX
                    while (index < end) {
                        path.lineTo(contourData.points[index] * size.width, contourData.points[index + 1] * size.height)
                        index += Metaballs.FIRST_POINT_INDEX
                    }
                    path.close()
                }
                contourIndex++
            }
            drawPath(path = path, brush = brush)
        }
    }
}
