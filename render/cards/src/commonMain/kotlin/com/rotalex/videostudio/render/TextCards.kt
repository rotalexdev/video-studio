package com.rotalex.videostudio.render

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun BannerTipCard(
    tip: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier =
                    Modifier
                        .background(palette.accent, RoundedCornerShape(8.dp))
                        .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "TIP",
                    color = palette.onAccent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = tip.uppercase(),
                color = palette.onBg,
                fontSize = 25.sp,
                lineHeight = 33.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Suppress("UnusedParameter", "LongParameterList") // §4.5 timing opt-in, unused for pixels
@Composable
fun KeywordPopCard(
    keyword: String,
    context: String,
    footer: String = "",
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    timing: CueTiming = CueTiming.Preview,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = context.uppercase(),
                color = palette.muted,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Box(
                modifier =
                    Modifier
                        .background(palette.accent, RoundedCornerShape(16.dp))
                        .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Text(
                    text = keyword.uppercase(),
                    color = palette.onAccent,
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (footer.isNotBlank()) {
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = footer,
                    color = palette.onBg,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun QuoteCardCard(
    quote: String,
    author: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(36.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "“",
                color = palette.accent,
                fontSize = 72.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = quote,
                color = palette.onBg,
                fontSize = 29.sp,
                lineHeight = 39.sp,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Box(
                modifier =
                    Modifier
                        .width(56.dp)
                        .height(4.dp)
                        .background(palette.accent),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = author.uppercase(),
                color = palette.muted,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun TypewriterCard(
    text: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .border(2.dp, palette.accent, RoundedCornerShape(16.dp))
                    .padding(24.dp),
        ) {
            Text(
                text = "> historial_bancario",
                color = palette.accent,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = text.take((text.length * Anim.easeOutCubic(Anim.segment(phase, 0.1f, 0.9f))).toInt()) + " █",
                color = palette.onBg,
                fontSize = 22.sp,
                lineHeight = 30.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
fun WordRiseCard(
    words: List<String>,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            words.forEachIndexed { index, word ->
                val isLast = index == words.lastIndex
                Text(
                    text = word.uppercase(),
                    color =
                        (if (isLast) palette.accent else palette.muted)
                            .copy(alpha = Anim.easeOutCubic(Anim.segment(phase, index * 0.16f, index * 0.16f + 0.34f))),
                    fontSize = if (isLast) 32.sp else 22.sp,
                    lineHeight = if (isLast) 38.sp else 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
                if (!isLast) {
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun BannerTipPreview() {
    BannerTipCard(tip = "Pagá la tarjeta antes del vencimiento")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun KeywordPopPreview() {
    KeywordPopCard(keyword = "evapora", context = "El 92% se", footer = "en 48 horas")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun QuoteCardPreview() {
    QuoteCardCard(
        quote = "No es falta de ingreso. Es fuga sin registro.",
        author = "Mentalidad Feroz",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun TypewriterPreview() {
    TypewriterCard(text = "92% del sueldo sale sin dejar rastro")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun WordRisePreview() {
    WordRiseCard(words = listOf("El dinero", "no falta", "se escapa"))
}
