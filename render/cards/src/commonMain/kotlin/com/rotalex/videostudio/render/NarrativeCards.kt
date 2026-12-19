package com.rotalex.videostudio.render

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ChatPlayCard(
    userText: String,
    replyText: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column {
            Box(
                modifier =
                    Modifier
                        .width(205.dp)
                        .background(palette.panel, RoundedCornerShape(18.dp))
                        .padding(16.dp),
            ) {
                Text(
                    text = userText,
                    color = palette.onBg,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = Anim.segment(phase, 0.35f, 0.55f) },
                horizontalArrangement = Arrangement.End,
            ) {
                Box(
                    modifier =
                        Modifier
                            .width(185.dp)
                            .background(palette.accent, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                ) {
                    Text(
                        text = replyText,
                        color = palette.onAccent,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun DefinitionCard(
    term: String,
    definition: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .border(2.dp, palette.accent, RoundedCornerShape(20.dp))
                    .background(palette.panel, RoundedCornerShape(20.dp))
                    .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = term.uppercase(),
                color = palette.accent,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier =
                    Modifier
                        .width(52.dp)
                        .height(4.dp)
                        .background(palette.accent),
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = definition,
                color = palette.onBg,
                fontSize = 18.sp,
                lineHeight = 25.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun DuelSplitCard(
    leftTitle: String,
    leftValue: String,
    rightTitle: String,
    rightValue: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(palette.panel)
                        .padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = leftTitle.uppercase(),
                        color = palette.muted,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = leftValue.uppercase(),
                        color = palette.onBg,
                        fontSize = 18.sp,
                        lineHeight = 22.sp,
                        maxLines = 1,
                        softWrap = false,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(palette.accent)
                        .padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = rightTitle.uppercase(),
                        color = palette.onAccent,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = rightValue.uppercase(),
                        color = palette.onAccent,
                        fontSize = 18.sp,
                        lineHeight = 22.sp,
                        maxLines = 1,
                        softWrap = false,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Box(
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .size(46.dp)
                    .background(palette.onBg, CircleShape)
                    .border(3.dp, palette.accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "VS",
                color = palette.onAccent,
                fontSize = 16.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
fun ListPopCard(
    title: String,
    items: List<String>,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column {
            Text(
                text = title.uppercase(),
                color = palette.muted,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(24.dp))
            items.forEachIndexed { index, item ->
                val isLast = index == items.lastIndex
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = Anim.segment(phase, index * 0.15f, index * 0.15f + 0.3f) }
                            .background(
                                if (isLast) palette.accent else palette.panel,
                                RoundedCornerShape(14.dp),
                            ).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(28.dp)
                                .background(
                                    if (isLast) palette.onAccent else palette.accent,
                                    CircleShape,
                                ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = (index + 1).toString(),
                            color = if (isLast) palette.onBg else palette.onAccent,
                            fontSize = 14.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = item,
                        color = if (isLast) palette.onAccent else palette.onBg,
                        fontSize = 17.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (!isLast) {
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
fun MythSwitchCard(
    myth: String,
    truth: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .border(2.dp, palette.muted.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "MITO",
                    color = palette.muted,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = myth,
                    color = palette.muted,
                    fontSize = 19.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.Bold,
                    textDecoration = TextDecoration.LineThrough,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "↓",
                color = palette.accent,
                fontSize = 28.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = Anim.segment(phase, 0.4f, 0.65f) }
                        .background(palette.accent, RoundedCornerShape(16.dp))
                        .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "VERDAD",
                    color = palette.onAccent,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = truth,
                    color = palette.onAccent,
                    fontSize = 19.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Suppress("UnusedParameter") // §4.5 timing opt-in, unused for pixels
@Composable
fun PollChipsCard(
    question: String,
    options: List<Pair<String, Int>>,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    timing: CueTiming = CueTiming.Preview,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column {
            Text(
                text = question,
                color = palette.onBg,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(28.dp))
            PollOptionsColumn(options = options, phase = phase, palette = palette)
        }
    }
}

@Composable
private fun PollOptionsColumn(
    options: List<Pair<String, Int>>,
    phase: Float,
    palette: CardPalette,
) {
    Column {
        options.forEachIndexed { index, option ->
            val isTop = index == 0
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = option.first,
                        color = if (isTop) palette.accent else palette.onBg,
                        fontSize = 16.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "${option.second}%",
                        color = if (isTop) palette.accent else palette.muted,
                        fontSize = 16.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .background(palette.muted.copy(alpha = 0.3f), RoundedCornerShape(50)),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth(option.second / 100f * Anim.easeOutCubic(phase))
                                .height(10.dp)
                                .background(
                                    if (isTop) palette.accent else palette.muted.copy(alpha = 0.7f),
                                    RoundedCornerShape(50),
                                ),
                    )
                }
            }
            if (index != options.lastIndex) {
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
fun QuizChipsCard(
    question: String,
    options: List<String>,
    correctIndex: Int,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = question,
                color = palette.onBg,
                fontSize = 25.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(30.dp))
            options.chunked(2).forEachIndexed { rowIndex, rowOptions ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    rowOptions.forEachIndexed { colIndex, option ->
                        val optionIndex = rowIndex * 2 + colIndex
                        val isCorrect = optionIndex == correctIndex
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .graphicsLayer {
                                        if (isCorrect) {
                                            val sPulse = 1f + 0.05f * kotlin.math.sin(phase * 12.566f)
                                            scaleX = sPulse
                                            scaleY = sPulse
                                        }
                                    }.background(
                                        if (isCorrect) palette.accent else palette.panel,
                                        RoundedCornerShape(14.dp),
                                    ).border(
                                        2.dp,
                                        if (isCorrect) palette.accent else palette.muted.copy(alpha = 0.45f),
                                        RoundedCornerShape(14.dp),
                                    ).padding(horizontal = 12.dp, vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (isCorrect) "✓ $option" else option,
                                color = if (isCorrect) palette.onAccent else palette.onBg,
                                fontSize = 15.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (colIndex != rowOptions.lastIndex) {
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                    }
                }
                if (rowIndex != options.chunked(2).lastIndex) {
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
fun LineRevealCard(
    lines: List<String>,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            lines.forEachIndexed { index, line ->
                val reveal = Anim.eased(phase, index * 0.18f, index * 0.18f + 0.42f)
                val isLast = index == lines.lastIndex
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier
                                .width(10.dp)
                                .height(34.dp)
                                .background(
                                    if (isLast) palette.accent else palette.muted.copy(alpha = 0.35f),
                                    RoundedCornerShape(5.dp),
                                ),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Box(modifier = Modifier.height(34.dp).clipToBounds()) {
                        Text(
                            text = line,
                            color = if (isLast) palette.accent else palette.onBg,
                            fontSize = 22.sp,
                            lineHeight = 34.sp,
                            maxLines = 1,
                            softWrap = false,
                            fontWeight = FontWeight.ExtraBold,
                            modifier =
                                Modifier.graphicsLayer {
                                    translationY = (1f - reveal) * 34.dp.toPx()
                                    alpha = reveal
                                },
                        )
                    }
                }
                if (!isLast) {
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun ChatPlayPreview() {
    ChatPlayCard(
        userText = "¿Por qué nunca llego a fin de mes?",
        replyText = "Porque no registrás la fuga diaria.",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun DefinitionCardPreview() {
    DefinitionCard(
        term = "fuga diaria",
        definition = "El dinero que sale en gastos chicos, todos los días, sin dejar registro.",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun DuelSplitPreview() {
    DuelSplitCard(
        leftTitle = "Sin registro",
        leftValue = "gastar",
        rightTitle = "Con registro",
        rightValue = "elegir",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun ListPopPreview() {
    ListPopCard(
        title = "Cerrá la fuga",
        items = listOf("Anotá cada gasto", "Clasificá por semana", "Revisá la fuga"),
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun MythSwitchPreview() {
    MythSwitchCard(
        myth = "Si ganás más, se resuelve solo",
        truth = "Si registrás, lo ves y lo cortás",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun PollChipsPreview() {
    PollChipsCard(
        question = "¿A dónde se va tu plata?",
        options = listOf("Delivery" to 38, "Comida" to 27, "Varios" to 35),
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun QuizChipsPreview() {
    QuizChipsCard(
        question = "¿Qué es la fuga diaria?",
        options = listOf("Gasto hormiga", "Sueldo bajo", "La tarjeta", "La suerte"),
        correctIndex = 0,
    )
}
