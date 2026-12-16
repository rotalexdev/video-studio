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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


@Composable
fun CornerBubbleCard(content: String, bubble: String, overlay: Boolean = false, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(modifier = Modifier.fillMaxSize().background(if (overlay) Color.Transparent else palette.bg)) {
        if (!overlay) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = content,
                    color = palette.muted,
                    fontSize = 64.sp,
                    lineHeight = 68.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(20.dp)
                .width(150.dp)
                .background(palette.accent, RoundedCornerShape(16.dp))
                .padding(14.dp),
        ) {
            Text(
                text = bubble,
                color = palette.onAccent,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
fun LowerThirdCard(content: String, name: String, role: String, overlay: Boolean = false, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(modifier = Modifier.fillMaxSize().background(if (overlay) Color.Transparent else palette.bg)) {
        if (!overlay) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = content,
                    color = palette.muted,
                    fontSize = 64.sp,
                    lineHeight = 68.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(56.dp)
                    .background(palette.accent),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = name,
                    color = palette.onBg,
                    fontSize = 21.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = role.uppercase(),
                    color = palette.accent,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun SidePanelCard(content: String, title: String, body: String, overlay: Boolean = false, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Row(modifier = Modifier.fillMaxSize().background(if (overlay) Color.Transparent else palette.bg)) {
        if (!overlay) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = content,
                    color = palette.muted,
                    fontSize = 36.sp,
                    lineHeight = 40.sp,
                    maxLines = 1,
                    softWrap = false,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        Column(
            modifier = Modifier
                .width(150.dp)
                .fillMaxHeight()
                .background(palette.panel)
                .padding(20.dp),
        ) {
            Text(
                text = title.uppercase(),
                color = palette.accent,
                fontSize = 17.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = body,
                color = palette.onBg,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            )
        }
    }
}

@Composable
fun HandCircleCard(context: String, circled: String, overlay: Boolean = false, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(if (overlay) Color.Transparent else palette.bg).padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = context.uppercase(),
                color = palette.muted,
                fontSize = 17.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Box(
                modifier = Modifier.size(width = 220.dp, height = 98.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(3.dp, palette.accent.copy(alpha = Anim.easeOutCubic(Anim.segment(phase, 0.2f, 0.7f))), CircleShape),
                )
                Text(
                    text = circled.uppercase(),
                    color = palette.onBg,
                    fontSize = 34.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Composable
fun HighlightSweepCard(before: String, highlight: String, after: String, overlay: Boolean = false, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(if (overlay) Color.Transparent else palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = buildAnnotatedString {
                append(before)
                withStyle(SpanStyle(background = palette.accent.copy(alpha = Anim.easeOutCubic(phase)), color = palette.onAccent)) {
                    append(highlight)
                }
                append(after)
            },
            color = palette.onBg,
            fontSize = 24.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SpotlightDimCard(text: String, overlay: Boolean = false, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(if (overlay) Color.Transparent else Color(0xFF120B0A).copy(alpha = Anim.easeOutCubic(Anim.segment(phase, 0f, 0.5f)))),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(230.dp)
                .background(palette.onBg.copy(alpha = 0.14f), CircleShape)
                .border(2.dp, palette.accent.copy(alpha = 0.5f), CircleShape)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text.uppercase(),
                color = palette.onBg,
                fontSize = 26.sp,
                lineHeight = 33.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun StrikeSwapCard(oldText: String, newText: String, overlay: Boolean = false, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(
        modifier = Modifier.fillMaxSize().background(if (overlay) Color.Transparent else palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = oldText.uppercase(),
                    color = palette.muted,
                    fontSize = 23.sp,
                    lineHeight = 27.sp,
                    maxLines = 1,
                    softWrap = false,
                    fontWeight = FontWeight.ExtraBold,
                    textDecoration = TextDecoration.LineThrough,
                    textAlign = TextAlign.Center,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(Anim.easeOutCubic(Anim.segment(phase, 0.2f, 0.7f)))
                        .height(4.dp)
                        .background(palette.accent),
                )
            }
            Spacer(modifier = Modifier.height(30.dp))
            Text(
                text = newText.uppercase(),
                color = palette.accent,
                fontSize = 34.sp,
                lineHeight = 39.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun StampInCard(text: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default, overlay: Boolean = false) {
    val slam = Anim.eased(phase, 0f, 0.35f)
    val settle = Anim.eased(phase, 0.1f, 0.75f)
    Box(
        modifier = Modifier.fillMaxSize()
            .background(if (overlay) Color.Transparent else palette.bg)
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .border(4.dp, palette.accent, RoundedCornerShape(14.dp))
                .padding(horizontal = 26.dp, vertical = 18.dp)
                .graphicsLayer {
                    rotationZ = -9f * (1f - settle)
                    scaleX = 1.7f - 0.7f * slam
                    scaleY = 1.7f - 0.7f * slam
                    alpha = Anim.segment(phase, 0f, 0.25f)
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text.uppercase(),
                color = palette.accent,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun CornerBubblePreview() {
    CornerBubbleCard(content = "92%", bubble = "se evapora en 48 horas")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun LowerThirdPreview() {
    LowerThirdCard(content = "92%", name = "Mentalidad Feroz", role = "Creador")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun SidePanelPreview() {
    SidePanelCard(
        content = "92%",
        title = "La fuga",
        body = "El dinero se va en gastos que nadie anota.",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun HandCirclePreview() {
    HandCircleCard(context = "El dinero no", circled = "falta")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun HighlightSweepPreview() {
    HighlightSweepCard(
        before = "El problema no es el ingreso: es la ",
        highlight = "fuga",
        after = " diaria.",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun SpotlightDimPreview() {
    SpotlightDimCard(text = "esto es lo que se escapa")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun StrikeSwapPreview() {
    StrikeSwapCard(oldText = "falta ingreso", newText = "falta registro")
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun StampInPreview() {
    StampInCard(text = "sin registro")
}
