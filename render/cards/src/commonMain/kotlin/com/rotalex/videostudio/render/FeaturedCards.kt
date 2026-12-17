package com.rotalex.videostudio.render

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ImpactOpenCard(text: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text.uppercase(),
            color = palette.onBg,
            fontSize = 34.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(10.dp)
                .background(palette.accent),
        )
    }
}

@Composable
fun StatCard(value: String, label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = value,
                modifier =
                    Modifier.graphicsLayer {
                        val s = 0.85f + 0.15f * Anim.eased(phase, 0f, 0.3f)
                        scaleX = s
                        scaleY = s
                    },
                color = palette.accent,
                fontSize = 76.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = label.uppercase(),
                color = palette.onBg,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun FollowCtaCard(text: String, button: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = text.uppercase(),
                color = palette.onBg,
                fontSize = 27.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(28.dp))
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val s = 1f + 0.04f * kotlin.math.sin(phase * 12.566f)
                        scaleX = s
                        scaleY = s
                    }
                    .background(palette.accent, RoundedCornerShape(50))
                    .padding(horizontal = 28.dp, vertical = 14.dp),
            ) {
                Text(
                    text = button.uppercase(),
                    color = palette.onAccent,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Composable
fun RotatingWordCard(
    before: String,
    words: List<String>,
    after: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val options = words.ifEmpty { listOf("evapora") }
    val count = options.size
    val slot = (phase * count).toInt().coerceIn(0, count - 1)
    val isLastSlot = slot == count - 1
    val localRaw = Anim.segment(phase, slot / count.toFloat(), (slot + 1) / count.toFloat())
    val local = if (isLastSlot) 0f else Anim.easeOutCubic(localRaw)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (before.isNotBlank()) {
                Text(
                    text = before,
                    color = palette.onBg,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(18.dp))
            }
            Box(modifier = Modifier.fillMaxWidth().height(52.dp).clipToBounds(), contentAlignment = Alignment.TopCenter) {
                Text(
                    text = options[slot].uppercase(),
                    color = palette.accent,
                    fontSize = 26.sp,
                    lineHeight = 52.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.graphicsLayer { translationY = -local * 52.dp.toPx() },
                )
                if (!isLastSlot) {
                    Text(
                        text = options[slot + 1].uppercase(),
                        color = palette.accent,
                        fontSize = 26.sp,
                        lineHeight = 52.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer { translationY = (1f - local) * 52.dp.toPx() },
                    )
                }
            }
            if (after.isNotBlank()) {
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = after,
                    color = palette.muted,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun ImpactOpenPreview() {
    ImpactOpenCard(text = "El 92 se evapora en 48 horas")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun StatCardPreview() {
    StatCard(value = "92%", label = "se evapora en 48 horas")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun FollowCtaPreview() {
    FollowCtaCard(
        text = "Elegí un número y registralo hoy",
        button = "Seguí la cuenta",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun ImpactOpenMidPreview() {
    ImpactOpenCard(text = "El 92 se evapora en 48 horas", phase = 0.35f)
}
