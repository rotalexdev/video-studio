package com.rotalex.videostudio.spike

import androidx.compose.runtime.Composable
import ma7moud3ly.fast.compose.ui.FastComposeContent
import ma7moud3ly.fast.compose.ui.rememberComposeCode

/**
 * Spike scene source fed to the fast-compose interpreter: a
 * self-contained `impact-open`-style frame (dark background,
 * accent shapes, big title) using foundation + Material3 text,
 * mirroring the API families the real cards use.
 */
val ImpactOpenSceneSource: String = """
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Composable
fun ImpactOpenScene() {
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xFF101418)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = Color(0xFFE8B44A),
                radius = size.minDimension * 0.32f,
                center = Offset(size.width * 0.5f, size.height * 0.42f),
            )
            drawCircle(
                color = Color.White,
                radius = size.minDimension * 0.40f,
                center = Offset(size.width * 0.5f, size.height * 0.42f),
                style = Stroke(width = 6f),
            )
            drawLine(
                color = Color(0xFFE8B44A),
                start = Offset(size.width * 0.15f, size.height * 0.85f),
                end = Offset(size.width * 0.85f, size.height * 0.85f),
                strokeWidth = 10f,
            )
        }
        Text(
            text = "IMPACT",
            color = Color.White,
            fontSize = 56.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
""".trimIndent()

/** Host composable proving the library links on every target. */
@Composable
fun SpikeHost() {
    val code = rememberComposeCode(ImpactOpenSceneSource)
    FastComposeContent(code, entry = "ImpactOpenScene")
}
