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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


@Composable
fun ImpactOpenCard(text: String, palette: CardPalette = CardPalette.Default) {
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
fun StatCard(value: String, label: String, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = value,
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
fun FollowCtaCard(text: String, button: String, palette: CardPalette = CardPalette.Default) {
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
