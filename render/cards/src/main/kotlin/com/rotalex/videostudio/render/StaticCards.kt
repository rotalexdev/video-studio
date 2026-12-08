package com.rotalex.videostudio.render

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
