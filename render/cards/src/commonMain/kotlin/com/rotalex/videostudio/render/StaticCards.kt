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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


@Composable
fun QuietStageCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(190.dp)
                .border(2.dp, palette.accent.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "quiet stage",
                color = palette.muted,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun SlowPushCard(value: String, label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(modifier = Modifier.fillMaxSize().background(palette.bg).padding(24.dp)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(3.dp, palette.accent, RoundedCornerShape(24.dp))
                .padding((24f - 8f * Anim.clamp01(phase)).dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
fun BlackSlamCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(6.dp)
                .background(Color.White),
        )
    }
}

@Composable
fun ColorSlamCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.accent),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(6.dp)
                .background(palette.onAccent),
        )
    }
}

@Composable
fun ShapeWipeCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg),
        contentAlignment = Alignment.Center,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .width(180.dp)
                    .height(18.dp)
                    .background(palette.accent),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .padding(start = 40.dp)
                    .width(210.dp)
                    .height(18.dp)
                    .background(palette.onBg),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .padding(start = 80.dp)
                    .width(240.dp)
                    .height(18.dp)
                    .background(palette.accent),
            )
        }
    }
}

@Composable
fun ThemeFlipCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Color.Black),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(palette.onBg),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(6.dp)
                .height(120.dp)
                .background(palette.accent),
        )
    }
}

@Composable
fun GradientDriftCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val drift = Anim.eased(phase, 0f, 1f)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val accentCenter = Offset(size.width * (0.22f + 0.38f * drift), size.height * (0.30f + 0.18f * drift))
            val accentBrush = Brush.radialGradient(
                colors = listOf(palette.accent.copy(alpha = 0.55f), palette.accent.copy(alpha = 0f)),
                center = accentCenter,
                radius = size.width * 0.62f,
            )
            drawCircle(brush = accentBrush, radius = size.width * 0.62f, center = accentCenter)
            val tertiaryCenter = Offset(size.width * (0.82f - 0.34f * drift), size.height * (0.78f - 0.16f * drift))
            val tertiaryBrush = Brush.radialGradient(
                colors =
                    listOf(
                        palette.tertiaryContainer.copy(alpha = 0.85f),
                        palette.tertiaryContainer.copy(alpha = 0f),
                    ),
                center = tertiaryCenter,
                radius = size.width * 0.5f,
            )
            drawCircle(brush = tertiaryBrush, radius = size.width * 0.5f, center = tertiaryCenter)
        }
        Box(
            modifier = Modifier.align(Alignment.Center).size(140.dp)
                .border(2.dp, palette.accent.copy(alpha = 0.3f), CircleShape),
        )
    }
}

@Composable
fun SlowPullCard(value: String, label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val settle = Anim.eased(phase, 0f, 0.85f)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg).padding(24.dp)) {
        Box(
            modifier = Modifier.fillMaxSize().border(3.dp, palette.accent, RoundedCornerShape(24.dp))
                .padding((16f + 8f * Anim.clamp01(phase)).dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    scaleX = 1.18f - 0.18f * settle
                    scaleY = 1.18f - 0.18f * settle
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

private const val WIPE_START_PHASE: Float = 0.15f
private const val WIPE_END_PHASE: Float = 0.85f

@Composable
fun DiagonalWipeCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val sweep = Anim.segment(phase, WIPE_START_PHASE, WIPE_END_PHASE)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stripeHalf = size.width * 0.22f
            val slant = size.height * 0.14f
            val centerX = size.width * (-0.35f + 1.7f * sweep)
            val path = Path().apply {
                moveTo(centerX - stripeHalf, size.height)
                lineTo(centerX + stripeHalf, size.height)
                lineTo(centerX + stripeHalf + slant, 0f)
                lineTo(centerX - stripeHalf + slant, 0f)
                close()
            }
            drawPath(path = path, color = palette.accent)
            drawLine(
                color = palette.onBg,
                start = Offset(centerX + stripeHalf + slant, 0f),
                end = Offset(centerX + stripeHalf, size.height),
                strokeWidth = 5.dp.toPx(),
            )
        }
    }
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun QuietStagePreview() {
    QuietStageCard()
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun SlowPushPreview() {
    SlowPushCard(value = "92%", label = "zoom lento")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun BlackSlamPreview() {
    BlackSlamCard()
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun ColorSlamPreview() {
    ColorSlamCard()
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun ShapeWipePreview() {
    ShapeWipeCard()
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun ThemeFlipPreview() {
    ThemeFlipCard()
}

@Composable
fun DroppingArrowCanvas(draw: Float, palette: CardPalette, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxWidth().height(110.dp)) {
        val start = Offset(size.width * 0.24f, 8.dp.toPx())
        val control = Offset(size.width * 0.62f, size.height * 0.35f)
        val end = Offset(size.width * 0.5f, size.height * 0.92f)
        val steps = 24
        val reached = (draw * steps).toInt().coerceAtLeast(1)
        var previous = start
        for (step in 1..reached) {
            val t = step / steps.toFloat()
            val inverse = 1f - t
            val point = Offset(
                x = inverse * inverse * start.x + 2f * inverse * t * control.x + t * t * end.x,
                y = inverse * inverse * start.y + 2f * inverse * t * control.y + t * t * end.y,
            )
            drawLine(
                color = palette.accent,
                start = previous,
                end = point,
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            previous = point
        }
        if (draw > 0.92f) {
            drawLine(
                color = palette.accent,
                start = end,
                end = Offset(end.x - 16.dp.toPx(), end.y - 20.dp.toPx()),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = palette.accent,
                start = end,
                end = Offset(end.x + 16.dp.toPx(), end.y - 20.dp.toPx()),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
fun ChapterTagCard(label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val enter = Anim.eased(phase, 0f, 0.7f)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Box(
            modifier = Modifier.align(Alignment.TopEnd).padding(20.dp)
                .background(palette.accent, RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .graphicsLayer {
                    translationX = (1f - enter) * 56.dp.toPx()
                    alpha = enter
                },
        ) {
            Text(
                text = label.uppercase(),
                color = palette.onAccent,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
fun BackPopCard(
    word: String,
    sublabel: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    overlay: Boolean = false,
) {
    val choreography = backPopChoreography(phase)
    Box(
        modifier = Modifier.fillMaxSize()
            .background(if (overlay) Color.Transparent else palette.bg)
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = word.uppercase(),
                color = palette.accent,
                fontSize = 34.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    scaleX = choreography["scale"] ?: 1f
                    scaleY = choreography["scale"] ?: 1f
                    alpha = choreography["wordAlpha"] ?: 1f
                },
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = sublabel.uppercase(),
                color = palette.muted,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer { alpha = choreography["subAlpha"] ?: 1f },
            )
        }
    }
}

/**
 * Back-pop choreography as named values (pinned by
 * ChoreographySnapshotTest): the hero `pop`/`scale` tracks keep
 * the easeOutBack curve the card already used over window
 * 0.1..0.7 — the DSL curve matching the current overshoot, so
 * pixels do not move — and the two alphas are linear segment
 * fades. Pure function of phase.
 */
internal fun backPopChoreography(phase: Float): Map<String, Float> {
    val sample =
        timeline(
            track("pop", 0f, 1f, 0.1f, 0.7f, CurveKind.EASE_OUT_BACK),
            track("scale", 0.7f, 1f, 0.1f, 0.7f, CurveKind.EASE_OUT_BACK),
            track("wordAlpha", 0f, 1f, 0f, 0.35f, CurveKind.LINEAR),
            track("subAlpha", 0f, 1f, 0.45f, 0.85f, CurveKind.LINEAR),
        ).sample(phase)
    return mapOf(
        "pop" to sample["pop"],
        "scale" to sample["scale"],
        "wordAlpha" to sample["wordAlpha"],
        "subAlpha" to sample["subAlpha"],
    )
}
