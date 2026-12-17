package com.rotalex.videostudio.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDrawStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun KaraokeFillCard(words: List<String>, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val tokens = words.ifEmpty { listOf("El", "92%", "se", "evapora", "sin", "registro.") }
    val annotated = buildAnnotatedString {
        tokens.forEachIndexed { index, word ->
            val fill = Anim.segment(phase, index / tokens.size.toFloat(), (index + 1) / tokens.size.toFloat())
            withStyle(SpanStyle(color = lerp(palette.muted, palette.accent, fill), fontWeight = FontWeight.ExtraBold)) {
                append(word.uppercase())
            }
            append(" ")
        }
    }
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = annotated,
            fontSize = 27.sp,
            lineHeight = 36.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun OutlineToFillCard(word: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val fill = Anim.eased(phase, 0.15f, 0.9f)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = word.uppercase(),
                color = palette.muted.copy(alpha = 0.55f),
                fontSize = 40.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                style = androidx.compose.ui.text.TextStyle(drawStyle = TextDrawStyle.Stroke(width = 2.5f)),
            )
            Text(
                text = word.uppercase(),
                color = palette.accent,
                fontSize = 40.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.drawWithContent {
                    clipRect(right = size.width * fill) {
                        this@drawWithContent.drawContent()
                    }
                },
            )
        }
    }
}

@Composable
fun SlideWordsCard(text: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val enter = Anim.eased(phase, 0f, 0.8f)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column {
                val streaks = listOf(0.55f, 0.8f, 0.65f)
                streaks.forEachIndexed { index, widthFactor ->
                    Box(
                        modifier = Modifier.width((120 * widthFactor * enter).dp).height(6.dp)
                            .background(palette.accent.copy(alpha = (1f - index * 0.22f) * enter)),
                    )
                    if (index < streaks.lastIndex) {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.width(18.dp))
            Text(
                text = text.uppercase(),
                color = palette.onBg,
                fontSize = 28.sp,
                lineHeight = 35.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.graphicsLayer {
                    translationX = (1f - enter) * 44.dp.toPx()
                    alpha = enter
                },
            )
        }
    }
}

@Composable
fun WordScrambleCard(word: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val alphabet = "ABCDEFGHIJKLMNÑOPQRSTUVWXYZ0123456789"
    val tick = (Anim.clamp01(phase) * 24f).toInt()
    val revealed = buildAnnotatedString {
        word.uppercase().forEachIndexed { index, target ->
            val settleAt = 0.3f + index * 0.12f
            val settled = phase >= settleAt
            val shown = if (settled) {
                target
            } else {
                alphabet[(index * 7 + tick * 13 + word.length) % alphabet.length]
            }
            withStyle(
                SpanStyle(
                    color = if (settled) palette.accent else palette.muted.copy(alpha = 0.55f),
                    fontWeight = FontWeight.ExtraBold,
                ),
            ) {
                append(shown)
            }
        }
    }
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = revealed,
            fontSize = 34.sp,
            lineHeight = 40.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun CenterOutCard(word: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val spread = Anim.eased(phase, 0f, 0.85f)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = word.uppercase(),
            color = palette.accent,
            fontSize = 34.sp,
            lineHeight = 42.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            style = androidx.compose.ui.text.TextStyle(letterSpacing = (10f * (1f - spread)).sp),
            modifier = Modifier.graphicsLayer { alpha = Anim.segment(phase, 0f, 0.45f) },
        )
    }
}

@Composable
fun BlindsCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val slats = 6
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Column(modifier = Modifier.fillMaxSize()) {
            for (index in 0 until slats) {
                val grow = Anim.eased(phase, index * 0.1f, index * 0.1f + 0.55f)
                Box(
                    modifier = Modifier.fillMaxWidth().weight(grow.coerceAtLeast(0.001f))
                        .background(if (index % 2 == 0) palette.accent else palette.panel),
                )
            }
        }
    }
}

@Composable
fun CircleWipeCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val sweep = Anim.eased(phase, 0f, 0.9f)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxRadius = size.width.coerceAtLeast(size.height)
            drawCircle(
                color = palette.accent,
                radius = maxRadius * sweep * 1.2f,
                center = Offset(size.width / 2f, size.height / 2f),
            )
        }
        if (phase > 0.75f) {
            Box(
                modifier = Modifier.align(Alignment.Center),
            ) {
                Text(
                    text = "—",
                    color = palette.onAccent,
                    fontSize = 40.sp,
                    lineHeight = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Composable
fun SplitFlipCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val open = Anim.eased(phase, 0.1f, 0.9f)
    val gap = (open * 0.5f).coerceIn(0f, 0.5f)
    Box(modifier = Modifier.fillMaxSize().background(palette.accent)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val half = size.height * (0.5f - gap)
            drawRect(
                color = palette.bg,
                topLeft = Offset(0f, 0f),
                size = Size(size.width, half),
            )
            drawRect(
                color = palette.bg,
                topLeft = Offset(0f, size.height - half),
                size = Size(size.width, half),
            )
            drawLine(
                color = palette.onAccent,
                start = Offset(size.width * 0.34f, size.height / 2f),
                end = Offset(size.width * (0.34f + 0.32f * open), size.height / 2f),
                strokeWidth = 6.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
fun FadeVeilCard(phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val sweep = Anim.segment(phase, 0.1f, 0.9f)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val bandHeight = size.height * 0.45f
            val centerY = size.height * (-0.25f + 1.5f * sweep)
            val brush = Brush.verticalGradient(
                colors =
                    listOf(
                        palette.accent.copy(alpha = 0f),
                        palette.accent.copy(alpha = 0.75f),
                        palette.accent.copy(alpha = 0f),
                    ),
                startY = centerY - bandHeight / 2f,
                endY = centerY + bandHeight / 2f,
            )
            drawRect(brush = brush)
            val dash = Path()
            dash.moveTo(size.width * 0.38f, size.height * 0.52f)
            dash.lineTo(size.width * 0.62f, size.height * 0.52f)
            drawPath(
                path = dash,
                color = palette.onBg.copy(alpha = 0.5f),
                style =
                    Stroke(
                        width = 4.dp.toPx(),
                        cap = StrokeCap.Round,
                    ),
            )
        }
    }
}
