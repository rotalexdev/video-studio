package com.rotalex.videostudio.render.posters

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rotalex.videostudio.render.CardPalette

/**
 * The six posterkit templates as pure `@Composable`s (legacy
 * `posterkit/engine/posterkit.js` layouts): token-pure colors from
 * [CardPalette], `*word*` accent in display text, kicker chip,
 * primary rule, and handle footer. Exported by rendering generated
 * preview sources through fast-compose.
 */
@Composable
fun CoverStatementPoster(
    statement: String,
    sub: String = "",
    kicker: String = "",
    handle: String = "",
    palette: CardPalette = CardPalette.Default,
) {
    PosterScaffold(palette, deco = true, kicker = kicker, handle = handle, tag = "") {
        DisplayText(statement, palette, fontSize = 24.sp)
        if (sub.isNotBlank()) {
            Spacer(modifier = Modifier.height(18.dp))
            SubText(sub, palette)
        }
    }
}

@Composable
fun CoverQuestionPoster(
    question: String,
    answer: String = "",
    kicker: String = "",
    handle: String = "",
    palette: CardPalette = CardPalette.Default,
) {
    PosterScaffold(palette, deco = true, kicker = kicker, handle = handle, tag = "") {
        DisplayText(question, palette, fontSize = 24.sp)
        Spacer(modifier = Modifier.height(16.dp))
        Rule(palette)
        if (answer.isNotBlank()) {
            Spacer(modifier = Modifier.height(14.dp))
            SubText(answer, palette)
        }
    }
}

@Composable
fun StatHeroPoster(
    value: String,
    suffix: String = "",
    label: String = "",
    percent: Int = 0,
    delta: String = "",
    deltaUp: Boolean = true,
    kicker: String = "",
    handle: String = "",
    palette: CardPalette = CardPalette.Default,
) {
    PosterScaffold(palette, deco = true, kicker = kicker, handle = handle, tag = "") {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                color = palette.accent,
                fontSize = 62.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            if (suffix.isNotBlank()) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = suffix,
                    color = palette.accent,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        if (delta.isNotBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.background(palette.tertiaryContainer, RoundedCornerShape(50)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = (if (deltaUp) "▲ " else "▼ ") + delta,
                    color = palette.onTertiaryContainer,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(modifier = Modifier.size(104.dp)) {
                val strokeWidth = 16.dp.toPx()
                drawArc(
                    color = palette.muted.copy(alpha = 0.35f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth),
                )
                drawArc(
                    color = palette.accent,
                    startAngle = -90f,
                    sweepAngle = percent.coerceIn(0, 100) * 3.6f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = label,
                color = palette.muted,
                fontSize = 16.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun QuotePoster(
    quote: String,
    author: String = "",
    kicker: String = "",
    handle: String = "",
    palette: CardPalette = CardPalette.Default,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = palette.primaryContainer.copy(alpha = 0.55f),
                radius = size.width * 0.62f,
                center = Offset(-size.width * 0.12f, -size.height * 0.04f),
            )
            drawCircle(
                color = palette.tertiaryContainer.copy(alpha = 0.45f),
                radius = size.width * 0.52f,
                center = Offset(size.width * 1.05f, size.height * 1.0f),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = quote,
                color = palette.onBg,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Rule(palette)
            if (author.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = author.uppercase(),
                    color = palette.muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (kicker.isNotBlank()) {
            Box(modifier = Modifier.align(Alignment.TopStart)) {
                KickerChip(kicker, palette)
            }
        }
        Box(modifier = Modifier.align(Alignment.BottomStart)) {
            PosterFooter(handle, "", palette)
        }
    }
}

@Composable
fun EndcardFollowPoster(
    initial: String,
    handle: String,
    tease: String = "",
    button: String = "SEGUIR",
    palette: CardPalette = CardPalette.Default,
) {
    PosterScaffold(palette, deco = false, kicker = "", handle = handle, tag = "") {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .background(palette.primaryContainer, CircleShape)
                    .border(3.dp, palette.bg, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initial.take(2).uppercase(),
                    color = palette.onPrimaryContainer,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = handle,
                color = palette.onBg,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            if (tease.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = tease.uppercase(),
                    color = palette.muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            PillButton(button, palette)
        }
    }
}

@Composable
fun EndcardListPoster(
    title: String,
    items: List<String>,
    button: String = "",
    handle: String = "",
    palette: CardPalette = CardPalette.Default,
) {
    PosterScaffold(palette, deco = false, kicker = "", handle = handle, tag = "RECAP") {
        Column(modifier = Modifier.fillMaxWidth()) {
            DisplayText(title, palette, fontSize = 28.sp, lineHeight = 34.sp)
            Spacer(modifier = Modifier.height(20.dp))
            items.take(3).forEachIndexed { index, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surfaceContainer, RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "✓",
                        color = palette.accent,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "${index + 1}. $item",
                        color = palette.onBg,
                        fontSize = 15.sp,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            if (button.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                PillButton(button, palette)
            }
        }
    }
}

@Composable
private fun PosterScaffold(
    palette: CardPalette,
    deco: Boolean,
    kicker: String,
    handle: String,
    tag: String,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg),
    ) {
        if (deco) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = palette.primaryContainer.copy(alpha = 0.55f),
                    radius = size.width * 0.62f,
                    center = Offset(-size.width * 0.12f, -size.height * 0.04f),
                )
                drawCircle(
                    color = palette.tertiaryContainer.copy(alpha = 0.45f),
                    radius = size.width * 0.52f,
                    center = Offset(size.width * 1.05f, size.height * 1.0f),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            if (kicker.isNotBlank()) {
                KickerChip(kicker, palette)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Column { content() }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 20.dp),
        ) {
            PosterFooter(handle, tag, palette)
        }
    }
}

@Composable
private fun KickerChip(text: String, palette: CardPalette) {
    Box(
        modifier = Modifier.background(palette.secondaryContainer, RoundedCornerShape(6.dp)),
    ) {
        Text(
            text = text.uppercase(),
            color = palette.onSecondaryContainer,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun PosterFooter(handle: String, tag: String, palette: CardPalette) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (handle.isNotBlank()) {
            Text(
                text = handle,
                color = palette.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        if (tag.isNotBlank()) {
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(palette.accent, CircleShape),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = tag,
                color = palette.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun DisplayText(
    text: String,
    palette: CardPalette,
    fontSize: androidx.compose.ui.unit.TextUnit,
) {
    Text(
        text = buildAnnotatedString {
            for (match in Regex("""\s+|\S+""").findAll(text)) {
                val token = match.value
                if (token.first().isWhitespace()) {
                    append(token)
                } else {
                    val accent = token.length > 2 && token.startsWith("*") && token.endsWith("*")
                    val clean = token.replace("*", "")
                    if (accent) {
                        withStyle(SpanStyle(color = palette.accent)) { append(clean) }
                    } else {
                        append(clean)
                    }
                }
            }
        },
        color = palette.onBg,
        fontSize = fontSize,
        fontWeight = FontWeight.ExtraBold,
    )
}

@Composable
private fun SubText(text: String, palette: CardPalette) {
    Text(
        text = text,
        color = palette.muted,
        fontSize = 16.sp,
    )
}

@Composable
private fun Rule(palette: CardPalette) {
    Box(
        modifier = Modifier
            .width(44.dp)
            .height(4.dp)
            .background(palette.accent, RoundedCornerShape(2.dp)),
    )
}

@Composable
private fun PillButton(text: String, palette: CardPalette) {
    Row(
        modifier = Modifier.background(palette.accent, RoundedCornerShape(50)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .padding(start = 18.dp)
                .size(10.dp)
                .graphicsLayer { rotationZ = 45f }
                .background(palette.onAccent),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            color = palette.onAccent,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(end = 22.dp, top = 10.dp, bottom = 10.dp),
        )
    }
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun CoverStatementPreview() {
    CoverStatementPoster(
        statement = "LA MOTIVACIÓN SE ACABA. EL *SISTEMA* NO.",
        sub = "Lo que sostiene cuando el ánimo baja.",
        kicker = "MENTALIDAD FEROZ",
        handle = "@mentalidad.feroz",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun CoverQuestionPreview() {
    CoverQuestionPoster(
        question = "¿POR QUÉ *FALLAN* LOS HÁBITOS?",
        answer = "Porque dependen del ánimo. Los sistemas no.",
        kicker = "ESTOICO DIARIO",
        handle = "@estoico.diario",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun StatHeroPreview() {
    StatHeroPoster(
        value = "92",
        suffix = "%",
        label = "de los que empiezan, abandona antes de la semana 8.",
        percent = 92,
        delta = "+12 pts vs 2024",
        deltaUp = true,
        kicker = "RIQUEZA MENTAL",
        handle = "@riqueza.mental",
    )
}

@Preview(widthDp = 270, heightDp = 270, showBackground = true)
@Composable
private fun QuotePosterPreview() {
    QuotePoster(
        quote = "No es que tengamos poco tiempo, es que perdemos mucho.",
        author = "Séneca",
        kicker = "ESTOICO DIARIO",
        handle = "@estoico.diario",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun EndcardFollowPreview() {
    EndcardFollowPoster(
        initial = "M",
        handle = "@mentalidad.feroz",
        tease = "PARTE 2 MAÑANA EN EL PERFIL",
        button = "SEGUIR",
    )
}

@Preview(widthDp = 270, heightDp = 480, showBackground = true)
@Composable
private fun EndcardListPreview() {
    EndcardListPoster(
        title = "3 REGLAS DEL SISTEMA",
        items = listOf(
            "Entrena aunque no quieras",
            "Mide solo lo esencial",
            "Repite hasta que aburra",
        ),
        button = "GUARDÁ ESTE VIDEO",
        handle = "@mentalidad.feroz",
    )
}
