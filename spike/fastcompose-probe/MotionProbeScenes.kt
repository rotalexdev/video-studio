package fastcomposeprobe

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.rotalex.videostudio.render.Motion
import com.rotalex.videostudio.render.SeededRandom

private val Bg = Color(0xFF1A0F0D)
private val Ink = Color(0xFFF5E9E2)
private val Accent = Color(0xFFF08A80)
private val Muted = Color(0xFFB9A49C)

@Composable
private fun Scene(label: String, content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().background(Bg).padding(20.dp)) {
        Column {
            Text(text = label, color = Ink, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(18.dp))
            Box(modifier = Modifier.fillMaxSize()) {
                content()
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun MotionProbeSprings() {
    Scene("Motion springs (dots past line = overshoot)") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val presets = listOf("morph", "soft", "snap", "settle")
            val rowHeight = size.height / presets.size
            for (row in presets.indices) {
                val baseline = rowHeight * (row + 1) - 24f
                val amplitude = rowHeight * 0.62f
                val targetY = baseline - amplitude
                drawLine(
                    color = Ink,
                    start = Offset(12f, targetY),
                    end = Offset(size.width - 12f, targetY),
                    strokeWidth = 3f,
                )
                for (step in 0..10) {
                    val phase = step.toFloat() / 10f
                    val value = when (presets[row]) {
                        "morph" -> Motion.springMorph(phase)
                        "soft" -> Motion.springSoft(phase)
                        "snap" -> Motion.springSnap(phase)
                        else -> Motion.springSettle(phase)
                    }
                    val x = 24f + phase * (size.width - 48f)
                    val y = baseline - value * amplitude
                    drawCircle(color = Accent, radius = 11f, center = Offset(x, y))
                }
            }
        }
    }
}

private fun easingAt(index: Int, x: Float): Float = when (index) {
    0 -> Motion.easeLinear(x)
    1 -> Motion.easeInQuad(x)
    2 -> Motion.easeOutQuad(x)
    3 -> Motion.easeInOutQuad(x)
    4 -> Motion.easeInCubic(x)
    5 -> Motion.easeOutCubic(x)
    6 -> Motion.easeInOutCubic(x)
    7 -> Motion.easeInQuart(x)
    8 -> Motion.easeOutQuart(x)
    9 -> Motion.easeInOutQuart(x)
    10 -> Motion.easeInQuint(x)
    11 -> Motion.easeOutQuint(x)
    12 -> Motion.easeInOutQuint(x)
    13 -> Motion.easeInSine(x)
    14 -> Motion.easeOutSine(x)
    15 -> Motion.easeInOutSine(x)
    16 -> Motion.easeInExpo(x)
    17 -> Motion.easeOutExpo(x)
    18 -> Motion.easeInOutExpo(x)
    19 -> Motion.easeInCirc(x)
    20 -> Motion.easeOutCirc(x)
    21 -> Motion.easeInOutCirc(x)
    22 -> Motion.easeInBack(x)
    23 -> Motion.easeOutBack(x)
    24 -> Motion.easeInOutBack(x)
    25 -> Motion.easeInBounce(x)
    26 -> Motion.easeOutBounce(x)
    27 -> Motion.easeInOutBounce(x)
    28 -> Motion.easeInElastic(x)
    29 -> Motion.easeOutElastic(x)
    30 -> Motion.easeInOutElastic(x)
    else -> Motion.easeLinear(x)
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun MotionProbeEasings() {
    Scene("Motion easings grid (31 curves, row-major)") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val columns = 5
            val rows = 7
            val cellWidth = size.width / columns
            val cellHeight = size.height / rows
            for (index in 0..30) {
                val col = index % columns
                val row = index / columns
                val left = col.toFloat() * cellWidth + 8f
                val top = row.toFloat() * cellHeight + 8f
                val innerWidth = cellWidth - 16f
                val innerHeight = cellHeight - 16f
                val path = Path()
                for (step in 0..40) {
                    val x = step.toFloat() / 40f
                    val y = easingAt(index, x)
                    val px = left + x * innerWidth
                    val py = top + innerHeight - y * innerHeight
                    if (step == 0) {
                        path.moveTo(px, py)
                    } else {
                        path.lineTo(px, py)
                    }
                }
                drawPath(path = path, color = Accent, style = Stroke(width = 4f))
                drawRect(
                    color = Muted,
                    topLeft = Offset(left - 4f, top - 4f),
                    size = androidx.compose.ui.geometry.Size(innerWidth + 8f, innerHeight + 8f),
                    style = Stroke(width = 1.5f),
                )
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun MotionProbeSeededPoints() {
    Scene("SeededRandom(42) 200 points") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val random = SeededRandom(42L)
            for (point in 0 until 200) {
                val x = random.nextFloat() * size.width
                val y = random.nextFloat() * size.height
                val color = if (point % 2 == 0) Accent else Ink
                drawCircle(color = color, radius = 5f, center = Offset(x, y))
            }
        }
    }
}
