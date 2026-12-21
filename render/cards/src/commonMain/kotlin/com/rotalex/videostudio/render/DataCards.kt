package com.rotalex.videostudio.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Suppress("UnusedParameter") // §4.5 timing opt-in, unused for pixels
@Composable
fun BarRiseCard(
    values: List<Int>,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    label: String = "",
    timing: CueTiming = CueTiming.Preview,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "GASTO POR SEMANA",
                color = palette.muted,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            if (label.isNotBlank()) {
                Text(
                    text = label,
                    color = palette.onBg,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(28.dp))
            BarRiseBars(values = values, phase = phase, palette = palette)
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(palette.muted.copy(alpha = 0.5f)),
            )
        }
    }
}

@Composable
private fun BarRiseBars(
    values: List<Int>,
    phase: Float,
    palette: CardPalette,
) {
    Row(
        modifier = Modifier.height(230.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        values.forEachIndexed { index, value ->
            Column(
                modifier = Modifier.width(38.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier =
                        Modifier
                            .width(26.dp)
                            .height((value * (barRiseChoreography(phase, values.size)["bar.$index"] ?: 0f)).toInt().dp)
                            .background(
                                if (index == values.lastIndex) palette.accent else palette.muted.copy(alpha = 0.55f),
                                RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
                            ),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = value.toString(),
                    color = palette.onBg,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun CounterRollCard(
    value: String,
    label: String,
    delta: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = CountAnimator.animateCount(value, phase),
                color = palette.accent,
                fontSize = 54.sp,
                lineHeight = 60.sp,
                maxLines = 1,
                softWrap = false,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = label.uppercase(),
                color = palette.onBg,
                fontSize = 19.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(18.dp))
            Box(
                modifier =
                    Modifier
                        .background(palette.accent, RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = delta,
                    color = palette.onAccent,
                    fontSize = 15.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Suppress("UnusedParameter") // §4.5 timing opt-in, unused for pixels
@Composable
fun ProgressRingCard(
    percent: Int,
    label: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    timing: CueTiming = CueTiming.Preview,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(220.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 22.dp.toPx()
                    drawArc(
                        color = palette.muted.copy(alpha = 0.35f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = stroke),
                    )
                    drawArc(
                        color = palette.accent,
                        startAngle = -90f,
                        sweepAngle = percent * 3.6f * Anim.easeOutCubic(phase),
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
                Text(
                    text = "$percent%",
                    color = palette.onBg,
                    fontSize = 46.sp,
                    lineHeight = 50.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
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
fun SliderStatCard(
    label: String,
    value: String,
    filledFraction: Float,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column {
            Text(
                text = label.uppercase(),
                color = palette.muted,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = value,
                color = palette.accent,
                fontSize = 64.sp,
                lineHeight = 68.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(28.dp))
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .background(palette.muted.copy(alpha = 0.35f), RoundedCornerShape(50)),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(filledFraction.coerceIn(0f, 1f) * Anim.easeOutCubic(phase))
                            .height(14.dp)
                            .background(palette.accent, RoundedCornerShape(50)),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row {
                Text(
                    text = "0",
                    color = palette.muted,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "100",
                    color = palette.muted,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun SparklineMetricCard(
    value: String,
    label: String,
    points: List<Int>,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column {
            Text(
                text = value,
                color = palette.accent,
                fontSize = 40.sp,
                lineHeight = 44.sp,
                maxLines = 1,
                softWrap = false,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = label.uppercase(),
                color = palette.muted,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(30.dp))
            Canvas(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(150.dp),
            ) {
                val path = Path()
                val visible = (points.size - 1) * Anim.clamp01(phase)
                points.forEachIndexed { index, point ->
                    val x = if (points.size == 1) 0f else index.toFloat() / (points.size - 1) * size.width
                    val y = size.height - (point / 100f) * size.height * 0.78f - size.height * 0.11f
                    if (index == 0) {
                        path.moveTo(x, y)
                    } else if (index.toFloat() <= visible) {
                        path.lineTo(x, y)
                    } else if ((index - 1).toFloat() < visible) {
                        val prevPoint = points[index - 1]
                        val prevX = (index - 1).toFloat() / (points.size - 1) * size.width
                        val prevY = size.height - (prevPoint / 100f) * size.height * 0.78f - size.height * 0.11f
                        val frac = visible - (index - 1).toFloat()
                        path.lineTo(prevX + (x - prevX) * frac, prevY + (y - prevY) * frac)
                    }
                }
                drawPath(
                    path = path,
                    color = palette.accent,
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
                )
                points.forEachIndexed { index, point ->
                    if (index.toFloat() <= visible) {
                        val x = if (points.size == 1) 0f else index.toFloat() / (points.size - 1) * size.width
                        val y = size.height - (point / 100f) * size.height * 0.78f - size.height * 0.11f
                        drawCircle(
                            color = palette.onBg,
                            radius = 5.dp.toPx(),
                            center =
                                androidx.compose.ui.geometry
                                    .Offset(x, y),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StepLineCard(
    steps: List<String>,
    currentIndex: Int,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "TU PROGRESO",
                color = palette.muted,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(36.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                steps.forEachIndexed { index, step ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(26.dp)
                                    .graphicsLayer {
                                        if (index ==
                                            currentIndex
                                        ) {
                                            val sPulse =
                                                1f + 0.18f * kotlin.math.sin(phase * 12.566f)
                                            scaleX = sPulse
                                            scaleY = sPulse
                                        }
                                    }.background(
                                        if (index <= currentIndex) {
                                            palette.accent
                                        } else {
                                            palette.muted.copy(alpha = 0.35f)
                                        },
                                        CircleShape,
                                    ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = (index + 1).toString(),
                                color = if (index <= currentIndex) palette.onAccent else palette.onBg,
                                fontSize = 13.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = step.uppercase(),
                            color = if (index <= currentIndex) palette.onBg else palette.muted,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            maxLines = 1,
                            softWrap = false,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(30.dp))
            Box(
                modifier =
                    Modifier
                        .width(120.dp)
                        .height(4.dp)
                        .background(palette.accent),
            )
        }
    }
}

@Composable
fun UnitGridCard(
    filled: Int,
    total: Int,
    label: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$filled de $total",
                color = palette.accent,
                fontSize = 44.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = label.uppercase(),
                color = palette.muted,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(30.dp))
            (0 until total).chunked(4).forEachIndexed { rowIndex, rowItems ->
                Row {
                    rowItems.forEachIndexed { colIndex, unitIndex ->
                        val shownFilled = (filled * Anim.easeOutCubic(phase)).toInt()
                        val filledUnit = unitIndex < shownFilled
                        Box(
                            modifier =
                                Modifier
                                    .size(44.dp)
                                    .background(
                                        if (filledUnit) palette.accent else palette.muted.copy(alpha = 0.25f),
                                        RoundedCornerShape(10.dp),
                                    ).border(
                                        2.dp,
                                        if (filledUnit) palette.accent else palette.muted.copy(alpha = 0.5f),
                                        RoundedCornerShape(10.dp),
                                    ),
                        )
                        if (colIndex != rowItems.lastIndex) {
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                    }
                }
                if (rowIndex != (0 until total).chunked(4).lastIndex) {
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
fun GaugeArcCard(
    percent: Int,
    label: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val clamped = percent.coerceIn(0, 100)
    val eased = Anim.easeOutCubic(phase)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(230.dp, 150.dp), contentAlignment = Alignment.BottomCenter) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 20.dp.toPx()
                    drawArc(
                        color = palette.muted.copy(alpha = 0.35f),
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        style = Stroke(width = stroke),
                    )
                    drawArc(
                        color = palette.accent,
                        startAngle = 180f,
                        sweepAngle = 180f * (clamped / 100f) * eased,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
                Text(
                    text = CountAnimator.animateCount("$clamped%", phase),
                    color = palette.onBg,
                    fontSize = 44.sp,
                    lineHeight = 48.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(bottom = 6.dp),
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

data class RaceSide(
    val label: String,
    val value: Int,
)

@Composable
fun CompareRaceCard(
    sideA: RaceSide,
    sideB: RaceSide,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            RaceRow(
                label = sideA.label,
                value = sideA.value,
                grow = Anim.eased(phase, 0f, 0.5f),
                barColor = palette.accent,
                palette = palette,
            )
            Spacer(modifier = Modifier.height(44.dp))
            RaceRow(
                label = sideB.label,
                value = sideB.value,
                grow = Anim.eased(phase, 0.3f, 0.8f),
                barColor = palette.onBg,
                palette = palette,
            )
        }
    }
}

@Composable
private fun RaceRow(
    label: String,
    value: Int,
    grow: Float,
    barColor: Color,
    palette: CardPalette,
) {
    val clamped = value.coerceIn(0, 100)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label.uppercase(),
                color = palette.muted,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$clamped%",
                color = barColor,
                fontSize = 24.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .background(palette.panel, RoundedCornerShape(9.dp)),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth((clamped / 100f * grow).coerceIn(0f, 1f))
                        .height(18.dp)
                        .background(barColor, RoundedCornerShape(9.dp)),
            )
        }
    }
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun BarRisePreview() {
    BarRiseCard(values = listOf(48, 92, 64, 128, 84))
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun CounterRollPreview() {
    CounterRollCard(value = "1.024", label = "se fueron sin registro", delta = "+38% este mes")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun ProgressRingPreview() {
    ProgressRingCard(percent = 68, label = "del sueldo registrado")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun SliderStatPreview() {
    SliderStatCard(label = "Ahorro real", value = "32%", filledFraction = 0.32f)
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun SparklineMetricPreview() {
    SparklineMetricCard(
        value = "$18.400",
        label = "fuga semanal",
        points = listOf(22, 38, 34, 56, 48, 72, 64, 88),
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun StepLinePreview() {
    StepLineCard(steps = listOf("Alta", "Plan", "Fondo", "Meta"), currentIndex = 1)
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun UnitGridPreview() {
    UnitGridCard(filled = 9, total = 12, label = "semanas con registro")
}

/**
 * Bar-rise choreography as named values: every bar rises
 * simultaneously with easeOutCubic over the full cue. The
 * `span = 1` stagger gives each bar the [0, 1] window, which
 * reproduces the pre-DSL simultaneous rise exactly (pinned by
 * ChoreographySnapshotTest). Keys are `bar.<index>` progress
 * values 0..1. Pure function of phase.
 */
internal fun barRiseChoreography(
    phase: Float,
    count: Int,
): Map<String, Float> {
    if (count <= 0) return emptyMap()
    val sample =
        BeatTimeline(
            staggerTracks(
                namePrefix = "bar",
                count = count,
                from = 0f,
                to = 1f,
                start = 0f,
                end = 1f,
                span = 1f,
                curve = CurveKind.EASE_OUT_CUBIC,
            ),
        ).sample(phase)
    val result = mutableMapOf<String, Float>()
    for (index in 0 until count) {
        result["bar.$index"] = sample["bar.$index"]
    }
    return result
}
