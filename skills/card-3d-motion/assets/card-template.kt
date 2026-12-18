package com.rotalex.videostudio.render

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Minimal strict skeleton: phase-only motion, draw-only 3D, palette roles,
// fixed root measure. Copy the shape, not the literal card.
@Composable
fun Template3DCard(
    label: String,
    phase: Float = 1f,
    palette: CardPalette = CardPalette.Default,
) {
    val tilt = Anim.eased(phase, 0f, 0.85f)
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg).padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .border(3.dp, palette.accent, RoundedCornerShape(18.dp))
                .background(palette.panel, RoundedCornerShape(18.dp))
                .padding(horizontal = 26.dp, vertical = 20.dp)
                .cardPerspective(tiltX = 10f * (1f - tilt), tiltY = -8f * (1f - tilt)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label.uppercase(),
                color = palette.onBg,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}
