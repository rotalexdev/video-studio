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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun TimelineDateCard(
    date: String,
    title: String,
    body: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val lineGrow = Anim.eased(phase, 0.1f, 0.8f)
    val textIn = Anim.eased(phase, 0.35f, 0.9f)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = date,
                    color = palette.accent,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier.width(4.dp).height(150.dp)
                        .background(palette.accent.copy(alpha = lineGrow), RoundedCornerShape(2.dp)),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(modifier = Modifier.size(13.dp).background(palette.accent, RoundedCornerShape(7.dp)))
            }
            Spacer(modifier = Modifier.width(22.dp))
            Column(
                modifier = Modifier.graphicsLayer {
                    translationX = (1f - textIn) * 24.dp.toPx()
                    alpha = textIn
                },
            ) {
                Text(
                    text = title,
                    color = palette.onBg,
                    fontSize = 25.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = body,
                    color = palette.muted,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun CardStackCard(lines: List<String>, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val cards = lines.ifEmpty { listOf("Registro", "Análisis", "Acción") }.take(3)
    val rotations = listOf(-5f, 3f, 0f)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(210.dp, 150.dp)) {
            cards.forEachIndexed { index, line ->
                val enter = Anim.eased(phase, index * 0.16f, index * 0.16f + 0.5f)
                val isTop = index == cards.lastIndex
                Box(
                    modifier = Modifier.size(190.dp, 120.dp).align(Alignment.Center)
                        .graphicsLayer {
                            rotationZ = rotations[index % rotations.size] * (1f - enter)
                            translationY = (1f - enter) * 26.dp.toPx()
                            alpha = enter
                        }
                        .background(if (isTop) palette.accent else palette.panel, RoundedCornerShape(16.dp))
                        .border(2.dp, if (isTop) palette.accent else palette.muted, RoundedCornerShape(16.dp))
                        .padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = line,
                        color = if (isTop) palette.onAccent else palette.onBg,
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun NumberSequenceCard(labels: List<String>, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val items = labels.ifEmpty { listOf("Registro", "Análisis", "Acción") }.take(3)
    val active = (phase * items.size).toInt().coerceIn(0, items.lastIndex)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row {
                items.forEachIndexed { index, _ ->
                    val isActive = index == active
                    val pop = Anim.eased(phase, index / items.size.toFloat(), (index + 1) / items.size.toFloat())
                    Text(
                        text = "0${index + 1}",
                        color = if (isActive) palette.accent else palette.muted.copy(alpha = 0.35f + 0.3f * pop),
                        fontSize = if (isActive) 44.sp else 30.sp,
                        lineHeight = 48.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.graphicsLayer {
                            scaleX = if (isActive) 1f else 0.92f
                            scaleY = if (isActive) 1f else 0.92f
                        },
                    )
                    if (index < items.lastIndex) {
                        Spacer(modifier = Modifier.width(18.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = items[active].uppercase(),
                color = palette.onBg,
                fontSize = 21.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val startAt = active / items.size.toFloat()
                    alpha = Anim.segment(phase, startAt, startAt + 0.2f)
                },
            )
        }
    }
}

@Composable
fun BigQuestionCard(question: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val rise = Anim.eased(phase, 0.05f, 0.8f)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
    ) {
        Text(
            text = "?",
            color = palette.accent.copy(alpha = 0.16f),
            fontSize = 300.sp,
            lineHeight = 300.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.align(Alignment.BottomEnd)
                .graphicsLayer {
                    scaleX = 0.8f + 0.2f * rise
                    scaleY = 0.8f + 0.2f * rise
                },
        )
        Text(
            text = question,
            color = palette.onBg,
            fontSize = 31.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth(fraction = 0.82f)
                .graphicsLayer {
                    translationY = (1f - rise) * 30.dp.toPx()
                    alpha = rise
                },
        )
    }
}

@Composable
fun ChecklistCard(items: List<String>, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val rows = items.ifEmpty { listOf("Registrar el gasto", "Revisar la fuga", "Apartar el ahorro") }.take(4)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            rows.forEachIndexed { index, item ->
                val check = checklistChoreography(phase, rows.size)["check.$index"] ?: 0f
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(34.dp).border(3.dp, palette.accent, RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (check > 0f) {
                            Canvas(modifier = Modifier.fillMaxSize().padding(5.dp)) {
                                val stroke = 4.dp.toPx()
                                drawLine(
                                    color = palette.accent,
                                    start = Offset(size.width * 0.08f, size.height * 0.52f),
                                    end = Offset(
                                        size.width * (0.08f + 0.3f * check),
                                        size.height * (0.52f + 0.34f * check),
                                    ),
                                    strokeWidth = stroke,
                                    cap = StrokeCap.Round,
                                )
                                if (check > 0.45f) {
                                    val second = (check - 0.45f) / 0.55f
                                    drawLine(
                                        color = palette.accent,
                                        start = Offset(size.width * 0.38f, size.height * 0.86f),
                                        end = Offset(
                                            size.width * (0.38f + 0.54f * second),
                                            size.height * (0.86f - 0.68f * second),
                                        ),
                                        strokeWidth = stroke,
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = item,
                        color = palette.onBg.copy(alpha = 0.45f + 0.55f * check),
                        fontSize = 21.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (index < rows.lastIndex) {
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
fun RouteDrawCard(
    label: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val progress = Anim.eased(phase, 0.05f, 0.9f)
    val pinIn = Anim.eased(phase, 0.78f, 1f)
    val routePoints = listOf(
        Offset(0.10f, 0.80f),
        Offset(0.34f, 0.46f),
        Offset(0.54f, 0.64f),
        Offset(0.76f, 0.32f),
        Offset(0.90f, 0.44f),
    )
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
    ) {
        DrawPathProgress(
            points = routePoints,
            progress = progress,
            color = palette.accent,
            strokeWidth = 5.dp,
            modifier = Modifier.fillMaxSize(),
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val start = Offset(size.width * 0.10f, size.height * 0.80f)
            drawCircle(color = palette.muted, radius = 7.dp.toPx(), center = start)
            val end = Offset(size.width * 0.90f, size.height * 0.44f)
            if (pinIn > 0f) {
                drawCircle(
                    color = palette.accent,
                    radius = 13.dp.toPx() * pinIn,
                    center = Offset(end.x, end.y - 14.dp.toPx() * pinIn),
                )
                drawCircle(
                    color = palette.onAccent,
                    radius = 5.dp.toPx() * pinIn,
                    center = Offset(end.x, end.y - 14.dp.toPx() * pinIn),
                )
            }
        }
        Text(
            text = label.uppercase(),
            color = palette.onBg,
            fontSize = 20.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.align(Alignment.TopStart)
                .graphicsLayer { alpha = Anim.segment(phase, 0f, 0.4f) },
        )
    }
}

/**
 * Checklist choreography as named values: item i check-drawing
 * eases out over window [i*0.2, i*0.2+0.35]. The current code
 * eased with easeOutCubic, so the declared tracks keep that
 * curve (a settle curve would change the values; pinned by
 * ChoreographySnapshotTest). Keys are `check.<index>`. Pure
 * function of phase.
 */
internal fun checklistChoreography(
    phase: Float,
    count: Int,
): Map<String, Float> {
    val tracks = mutableListOf<Track>()
    for (index in 0 until count) {
        tracks.add(
            track(
                name = "check.$index",
                from = 0f,
                to = 1f,
                start = index * 0.2f,
                end = index * 0.2f + 0.35f,
                curve = CurveKind.EASE_OUT_CUBIC,
            ),
        )
    }
    val sample = BeatTimeline(tracks).sample(phase)
    val result = mutableMapOf<String, Float>()
    for (index in 0 until count) {
        result["check.$index"] = sample["check.$index"]
    }
    return result
}
