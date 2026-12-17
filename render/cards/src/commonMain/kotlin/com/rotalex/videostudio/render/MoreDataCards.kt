package com.rotalex.videostudio.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

data class DonutPart(val label: String, val share: Int)

@Composable
fun DonutSplitCard(parts: List<DonutPart>, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val colors = listOf(palette.accent, palette.onBg, palette.muted)
    val total = parts.sumOf { it.share }.coerceAtLeast(1)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(210.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 30.dp.toPx()
                    drawArc(
                        color = palette.muted.copy(alpha = 0.25f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = stroke),
                    )
                    var start = -90f
                    parts.forEachIndexed { index, part ->
                        val shareProgress = Anim.eased(phase, index * 0.18f, 0.55f + index * 0.18f)
                        val sweep = 360f * (part.share / total.toFloat()) * shareProgress
                        drawArc(
                            color = colors[index % colors.size],
                            startAngle = start,
                            sweepAngle = sweep,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        start += 360f * (part.share / total.toFloat())
                    }
                }
                Text(
                    text = parts.firstOrNull()?.let { "${it.share}%" } ?: "0%",
                    color = palette.onBg,
                    fontSize = 34.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
            parts.forEachIndexed { index, part ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(12.dp)
                            .background(colors[index % colors.size], CircleShape),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = part.label.uppercase(),
                        color = palette.muted,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "${part.share}%",
                        color = palette.onBg,
                        fontSize = 17.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                if (index < parts.lastIndex) {
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
fun ThermometerCard(percent: Int, label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val clamped = percent.coerceIn(0, 100)
    val fill = clamped / 100f * Anim.eased(phase, 0f, 0.85f)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.width(56.dp).height(210.dp).border(3.dp, palette.muted, RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(fraction = 1f).fillMaxHeight(fill)
                        .background(palette.accent, RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier.size(78.dp)
                    .background(palette.accent, CircleShape)
                    .border(3.dp, palette.muted, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = Anim.animateCount("$clamped%", phase),
                    color = palette.onAccent,
                    fontSize = 19.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = label.uppercase(),
                color = palette.muted,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun RingTicksCard(percent: Int, label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val clamped = percent.coerceIn(0, 100)
    val filledTicks = (60 * clamped / 100f * Anim.easeOutCubic(phase)).toInt()
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val innerR = size.width * 0.36f
                    val outerR = size.width * 0.46f
                    for (tick in 0 until 60) {
                        val angle = (tick * 6f - 90f) * (3.14159f / 180f)
                        val filled = tick < filledTicks
                        drawLine(
                            color = if (filled) palette.accent else palette.muted.copy(alpha = 0.32f),
                            start = Offset(center.x + innerR * cos(angle), center.y + innerR * sin(angle)),
                            end = Offset(center.x + outerR * cos(angle), center.y + outerR * sin(angle)),
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
                Text(
                    text = Anim.animateCount("$clamped%", phase),
                    color = palette.onBg,
                    fontSize = 42.sp,
                    lineHeight = 46.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = label.uppercase(),
                color = palette.muted,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun AreaFillCard(
    value: String,
    label: String,
    points: List<Int>,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val bars = points.ifEmpty { listOf(22, 38, 34, 56, 48, 72, 64, 88) }
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = value,
                color = palette.onBg,
                fontSize = 46.sp,
                lineHeight = 50.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = label.uppercase(),
                color = palette.muted,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(28.dp))
            Canvas(modifier = Modifier.fillMaxWidth().height(170.dp)) {
                val reveal = Anim.eased(phase, 0f, 0.9f)
                val stepX = size.width / (bars.size - 1).coerceAtLeast(1)
                val maxPoint = bars.max().coerceAtLeast(1)
                val linePath = Path()
                bars.forEachIndexed { index, point ->
                    val x = stepX * index
                    val y = size.height - (point / maxPoint.toFloat()) * size.height * 0.9f * reveal
                    if (index == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
                }
                val areaPath = Path()
                areaPath.addPath(linePath)
                areaPath.lineTo(size.width, size.height)
                areaPath.lineTo(0f, size.height)
                areaPath.close()
                drawPath(path = areaPath, color = palette.accent.copy(alpha = 0.32f))
                drawPath(
                    path = linePath,
                    color = palette.accent,
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                )
                bars.forEachIndexed { index, point ->
                    val x = stepX * index
                    val y = size.height - (point / maxPoint.toFloat()) * size.height * 0.9f * reveal
                    drawCircle(color = palette.onBg, radius = 5.dp.toPx(), center = Offset(x, y))
                }
            }
        }
    }
}

@Composable
fun WaveformBarsCard(values: List<Int>, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val source = values.ifEmpty { listOf(18, 42, 26, 60, 34, 78, 52, 88, 44, 66) }
    val bars = (0 until 24).map { source[it % source.size] }
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(190.dp)) {
            val barWidth = size.width / bars.size
            bars.forEachIndexed { index, value ->
                val grow = Anim.eased(phase, index * 0.02f, index * 0.02f + 0.5f)
                val height = (value.coerceIn(0, 100) / 100f) * size.height * 0.86f * grow
                val centerX = barWidth * (index + 0.5f)
                val top = (size.height - height) / 2f
                drawLine(
                    color = if (index % 3 == 0) palette.accent else palette.onBg.copy(alpha = 0.75f),
                    start = Offset(centerX, top),
                    end = Offset(centerX, top + height),
                    strokeWidth = barWidth * 0.42f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
