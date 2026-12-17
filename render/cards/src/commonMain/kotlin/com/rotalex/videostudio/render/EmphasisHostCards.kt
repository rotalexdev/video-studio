package com.rotalex.videostudio.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SpotlightRingCard(
    text: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    overlay: Boolean = false,
) {
    Box(
        modifier = Modifier.fillMaxSize()
            .background(if (overlay) Color.Transparent else palette.bg)
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            for (index in 0..1) {
                val progress = Anim.segment(phase, index * 0.3f, index * 0.3f + 0.7f)
                drawCircle(
                    color = palette.accent.copy(alpha = (1f - progress) * 0.6f),
                    radius = (30f + progress * 130f).dp.toPx(),
                    center = center,
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
        }
        Text(
            text = text,
            color = palette.accent,
            fontSize = 27.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SlashRevealCard(
    before: String,
    slashWord: String,
    after: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    overlay: Boolean = false,
) {
    val sweep = Anim.eased(phase, 0.15f, 0.8f)
    Box(
        modifier = Modifier.fillMaxSize()
            .background(if (overlay) Color.Transparent else palette.bg)
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = before + slashWord + after,
            color = palette.onBg,
            fontSize = 26.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val start = Offset(size.width * 0.16f, size.height * 0.66f)
            val end = Offset(size.width * 0.84f, size.height * 0.34f)
            val head = Offset(size.width * (0.16f + 0.68f * sweep), size.height * (0.66f - 0.32f * sweep))
            if (sweep > 0f) {
                drawLine(
                    color = palette.accent,
                    start = start,
                    end = head,
                    strokeWidth = 6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
fun BracketFocusCard(
    text: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    overlay: Boolean = false,
) {
    val close = Anim.eased(phase, 0f, 0.8f)
    Box(
        modifier = Modifier.fillMaxSize()
            .background(if (overlay) Color.Transparent else palette.bg)
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box {
            Canvas(modifier = Modifier.matchParentSize()) {
                val inset = (1f - close) * 18.dp.toPx()
                val arm = 24.dp.toPx()
                val stroke = 4.dp.toPx()
                val cap = StrokeCap.Round
                fun corner(origin: Offset, dx: Float, dy: Float) {
                    drawLine(
                        color = palette.accent,
                        start = Offset(origin.x + dx * arm, origin.y),
                        end = origin,
                        strokeWidth = stroke,
                        cap = cap,
                    )
                    drawLine(
                        color = palette.accent,
                        start = origin,
                        end = Offset(origin.x, origin.y + dy * arm),
                        strokeWidth = stroke,
                        cap = cap,
                    )
                }
                corner(Offset(inset, inset), 1f, 1f)
                corner(Offset(size.width - inset, inset), -1f, 1f)
                corner(Offset(inset, size.height - inset), 1f, -1f)
                corner(Offset(size.width - inset, size.height - inset), -1f, -1f)
            }
            Text(
                text = text,
                color = palette.onBg,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(22.dp),
            )
        }
    }
}

@Composable
fun ArrowDropCard(
    context: String,
    target: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    overlay: Boolean = false,
) {
    val draw = Anim.eased(phase, 0.1f, 0.85f)
    Box(
        modifier = Modifier.fillMaxSize()
            .background(if (overlay) Color.Transparent else palette.bg)
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(modifier = Modifier.fillMaxWidth().height(110.dp)) {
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
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = context,
                color = palette.muted,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer { alpha = Anim.segment(phase, 0f, 0.4f) },
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = target,
                color = palette.accent,
                fontSize = 29.sp,
                lineHeight = 35.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val pop = Anim.eased(phase, 0.55f, 0.95f)
                    scaleX = 0.8f + 0.2f * pop
                    scaleY = 0.8f + 0.2f * pop
                    alpha = pop
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MagnetWordsCard(
    words: List<String>,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
    overlay: Boolean = false,
) {
    Box(
        modifier = Modifier.fillMaxSize()
            .background(if (overlay) Color.Transparent else palette.bg)
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.Center,
        ) {
            words.forEachIndexed { index, word ->
                val pop = Anim.eased(phase, index * 0.09f, index * 0.09f + 0.3f)
                Text(
                    text = word.uppercase(),
                    color = if (index == words.lastIndex) palette.accent else palette.onBg,
                    fontSize = 24.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.graphicsLayer {
                        scaleX = 0.6f + 0.4f * pop
                        scaleY = 0.6f + 0.4f * pop
                        alpha = pop
                    },
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
        }
    }
}

@Composable
fun LiveBadgeCard(label: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val pulse = 0.55f + 0.45f * sin(Anim.clamp01(phase) * 6.283f).toFloat()
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.TopStart).padding(20.dp)
                .border(2.dp, palette.accent, RoundedCornerShape(50))
                .background(palette.panel, RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 9.dp),
        ) {
            Box(
                modifier = Modifier.size(11.dp)
                    .background(palette.accent.copy(alpha = pulse.coerceIn(0f, 1f)), CircleShape),
            )
            Spacer(modifier = Modifier.width(9.dp))
            Text(
                text = label.uppercase(),
                color = palette.onBg,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
fun TickerStripCard(text: String, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(48.dp)
                .background(palette.accent)
                .clipToBounds(),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = text.uppercase(),
                color = palette.onAccent,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    translationX = (0.5f - Anim.clamp01(phase)) * 480.dp.toPx()
                },
            )
        }
    }
}

@Composable
fun AvatarIntroCard(
    name: String,
    role: String,
    initials: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val avatarIn = Anim.eased(phase, 0f, 0.45f)
    val textIn = Anim.eased(phase, 0.25f, 0.8f)
    Box(modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(76.dp).background(palette.accent, CircleShape)
                    .graphicsLayer {
                        scaleX = avatarIn
                        scaleY = avatarIn
                        alpha = avatarIn
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initials.uppercase(),
                    color = palette.onAccent,
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(modifier = Modifier.width(18.dp))
            Column(
                modifier = Modifier.graphicsLayer {
                    translationX = (1f - textIn) * -28.dp.toPx()
                    alpha = textIn
                },
            ) {
                Text(
                    text = name,
                    color = palette.onBg,
                    fontSize = 23.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = role.uppercase(),
                    color = palette.muted,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun QrFrameCard(label: String, seed: Int = 7, phase: Float = 1f, palette: CardPalette = CardPalette.Default) {
    val grow = Anim.eased(phase, 0f, 0.7f)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(190.dp)
                    .background(palette.onBg, RoundedCornerShape(18.dp))
                    .padding(18.dp)
                    .graphicsLayer {
                        scaleX = grow
                        scaleY = grow
                        alpha = Anim.segment(phase, 0f, 0.4f)
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cells = 11
                    val cell = size.width / cells
                    for (row in 0 until cells) {
                        for (col in 0 until cells) {
                            val inFinder =
                                (row < 3 && col < 3) || (row < 3 && col > cells - 4) || (row > cells - 4 && col < 3)
                            val localRow = if (row > cells - 4) row - (cells - 3) else row
                            val localCol = if (col > cells - 4) col - (cells - 3) else col
                            val filled = if (inFinder) {
                                localRow == 0 || localRow == 2 || localCol == 0 || localCol == 2 ||
                                    (localRow == 1 && localCol == 1)
                            } else {
                                ((row * 31 + col * 17 + seed * 13) % 3) != 1
                            }
                            if (filled) {
                                drawRect(
                                    color = palette.bg,
                                    topLeft = Offset(col * cell, row * cell),
                                    size = androidx.compose.ui.geometry.Size(cell, cell),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = label.uppercase(),
                color = palette.muted,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer { alpha = Anim.segment(phase, 0.3f, 0.8f) },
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
