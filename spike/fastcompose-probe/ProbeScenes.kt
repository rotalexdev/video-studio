package fastcomposeprobe

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private val Bg = Color(0xFF14100E)
private val Ink = Color(0xFFFFEDEA)
private val Accent = Color(0xFFFFB4AC)
private val Muted = Color(0xFFCDB8B3)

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
private fun ProbeDrawPathCubic() {
    Scene("drawPath cubic") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = Path().apply {
                moveTo(30f, size.height * 0.7f)
                cubicTo(size.width * 0.3f, 0f, size.width * 0.6f, size.height, size.width - 30f, size.height * 0.3f)
            }
            drawPath(path = path, color = Accent, style = Stroke(width = 12f, cap = StrokeCap.Round))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDrawArc() {
    Scene("drawArc") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawArc(color = Muted, startAngle = 0f, sweepAngle = 360f, useCenter = false, style = Stroke(width = 10f))
            drawArc(color = Accent, startAngle = -90f, sweepAngle = 220f, useCenter = true)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeRadialGradient() {
    Scene("radialGradient") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(colors = listOf(Accent, Color(0xFF271816)), center = Offset(size.width / 2f, size.height / 2f), radius = size.width * 0.45f),
                radius = size.width * 0.45f,
                center = Offset(size.width / 2f, size.height / 2f),
            )
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeVerticalGradient() {
    Scene("verticalGradient") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(colors = listOf(Accent, Muted, Ink)),
            )
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeClipRectDrawWithContent() {
    Scene("clipRect+drawWithContent") {
        Box(
            modifier = Modifier.fillMaxSize().drawWithContent {
                clipRect(right = size.width * 0.5f) {
                    this@drawWithContent.drawContent()
                }
            }.background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "HALF", color = Bg, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeGraphicsLayerBasic() {
    Scene("graphicsLayer basics") {
        Box(
            modifier = Modifier.fillMaxSize()
                .graphicsLayer { alpha = 0.55f; translationX = 60f; scaleX = 0.7f; scaleY = 0.7f }
                .background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "MOVED", color = Bg, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeAnnotatedSpan() {
    Scene("AnnotatedString SpanStyle") {
        Text(
            text = buildAnnotatedString {
                append("plain ")
                withStyle(SpanStyle(color = Accent, fontWeight = FontWeight.ExtraBold)) { append("ACCENT") }
                append(" end")
            },
            color = Ink,
            fontSize = 30.sp,
        )
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeBorderShapes() {
    Scene("border shapes") {
        Column {
            Box(modifier = Modifier.size(150.dp).border(4.dp, Accent, CircleShape))
            Spacer(modifier = Modifier.height(24.dp))
            Box(modifier = Modifier.size(180.dp).border(4.dp, Ink, RoundedCornerShape(28.dp)))
        }
    }
}


@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDrawRoundRect() {
    Scene("drawRoundRect") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRoundRect(color = Accent, cornerRadius = androidx.compose.ui.geometry.CornerRadius(40f, 40f), size = Size(size.width * 0.8f, size.height * 0.4f))
            drawRoundRect(color = Ink, cornerRadius = androidx.compose.ui.geometry.CornerRadius(40f, 40f), size = Size(size.width * 0.8f, size.height * 0.4f), style = Stroke(width = 8f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDrawOval() {
    Scene("drawOval") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawOval(color = Accent, size = Size(size.width * 0.85f, size.height * 0.4f))
            drawOval(color = Ink, size = Size(size.width * 0.6f, size.height * 0.28f), style = Stroke(width = 8f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDrawPoints() {
    Scene("drawPoints") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pts = listOf(Offset(60f, 80f), Offset(200f, 160f), Offset(120f, 300f), Offset(320f, 240f), Offset(420f, 380f))
            drawPoints(points = pts, pointMode = androidx.compose.ui.graphics.PointMode.Points, color = Accent, strokeWidth = 22f, cap = StrokeCap.Round)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeStrokeCapJoin() {
    Scene("StrokeCap+Join Round") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = Path().apply {
                moveTo(40f, 320f)
                lineTo(220f, 60f)
                lineTo(400f, 320f)
            }
            drawPath(path = path, color = Accent, style = Stroke(width = 26f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDashPathEffect() {
    Scene("dashPathEffect") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = Path().apply {
                moveTo(30f, 120f)
                lineTo(size.width - 30f, 120f)
            }
            drawPath(path = path, color = Accent, style = Stroke(width = 14f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(28f, 18f), 0f)))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeCornerPathEffect() {
    Scene("cornerPathEffect") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = Path().apply {
                moveTo(40f, 300f)
                lineTo(200f, 80f)
                lineTo(360f, 300f)
            }
            drawPath(path = path, color = Ink, style = Stroke(width = 12f, pathEffect = PathEffect.cornerPathEffect(radius = 30f)))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbePathMeasure() {
    Scene("PathMeasure") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = Path().apply {
                moveTo(40f, 300f)
                quadraticBezierTo(240f, 40f, 440f, 300f)
            }
            val measure = androidx.compose.ui.graphics.PathMeasure()
            measure.setPath(path, false)
            val half = measure.length * 0.5f
            val pos = measure.getPosition(half)
            val segment = Path()
            measure.getSegment(0f, half, segment)
            drawPath(path = segment, color = Accent, style = Stroke(width = 14f))
            drawCircle(color = Ink, radius = 14f, center = pos)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbePathAddArc() {
    Scene("Path addArc") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = Path().apply {
                addArc(Rect(60f, 60f, 420f, 300f), 180f, 300f)
            }
            drawPath(path = path, color = Accent, style = Stroke(width = 12f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbePathUnionOp() {
    Scene("Path op Union") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val a = Path().apply { addOval(Rect(40f, 80f, 300f, 340f)) }
            val b = Path().apply { addOval(Rect(180f, 160f, 440f, 420f)) }
            val union = Path()
            union.op(a, b, PathOperation.Union)
            drawPath(path = union, color = Accent)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeTranslateScope() {
    Scene("translate scope") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            translate(left = 90f, top = 120f) {
                drawCircle(color = Accent, radius = 90f)
            }
            drawCircle(color = Ink, radius = 10f, center = Offset(90f, 120f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeRotatePivot() {
    Scene("rotate pivot") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            rotate(degrees = 35f, pivot = Offset(size.width / 2f, size.height / 2f)) {
                drawRect(color = Accent, topLeft = Offset(size.width / 2f - 120f, size.height / 2f - 50f), size = Size(240f, 100f))
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeScaleUniform() {
    Scene("scale uniform") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            scale(scale = 1.5f, pivot = Offset(size.width / 2f, size.height / 2f)) {
                drawCircle(color = Accent, radius = 80f, center = Offset(size.width / 2f, size.height / 2f))
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeScaleNonUniform() {
    Scene("scale XY pivot") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            scale(scaleX = 1.5f, scaleY = 0.55f, pivot = Offset(size.width / 2f, size.height / 2f)) {
                drawCircle(color = Accent, radius = 100f, center = Offset(size.width / 2f, size.height / 2f))
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeWithTransform() {
    Scene("withTransform") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            withTransform({
                translate(left = 60f, top = 60f)
                rotate(degrees = 25f)
                scale(scale = 0.8f)
            }) {
                drawRoundRect(color = Accent, size = Size(260f, 160f))
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeClipPathCircle() {
    Scene("clipPath circle") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val circle = Path().apply { addOval(Rect(60f, 60f, 420f, 420f)) }
            clipPath(circle) {
                drawRect(color = Accent)
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeClipRectDifference() {
    Scene("clipRect Difference") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            clipRect(left = 120f, top = 120f, right = 360f, bottom = 360f, clipOp = androidx.compose.ui.graphics.ClipOp.Difference) {
                drawRect(color = Accent)
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeInsetScope() {
    Scene("inset scope") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            inset(horizontal = 70f, vertical = 110f) {
                drawRect(color = Accent)
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeLinearGradientAngled() {
    Scene("linearGradient angled") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Accent, Muted, Ink),
                    start = Offset(0f, size.height),
                    end = Offset(size.width, 0f),
                ),
            )
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeSweepGradient() {
    Scene("sweepGradient") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.sweepGradient(colors = listOf(Accent, Ink, Muted, Accent), center = Offset(size.width / 2f, size.height / 2f)),
                radius = size.width * 0.42f,
                center = Offset(size.width / 2f, size.height / 2f),
            )
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeBlendMultiply() {
    Scene("BlendMode.Multiply") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Color(0xFFFF8A80), radius = 150f, center = Offset(size.width * 0.38f, size.height * 0.45f))
            drawCircle(color = Color(0xFF82B1FF), radius = 150f, center = Offset(size.width * 0.62f, size.height * 0.55f), blendMode = BlendMode.Multiply)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeBlendScreen() {
    Scene("BlendMode.Screen") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Color(0xFF69F0AE), radius = 150f, center = Offset(size.width * 0.38f, size.height * 0.45f))
            drawCircle(color = Color(0xFFFF4081), radius = 150f, center = Offset(size.width * 0.62f, size.height * 0.55f), blendMode = BlendMode.Screen)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeBlendClear() {
    Scene("BlendMode.Clear") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = Accent)
            drawCircle(color = Color.Transparent, radius = 110f, center = Offset(size.width / 2f, size.height / 2f), blendMode = BlendMode.Clear)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDrawRectAlpha() {
    Scene("drawRect alpha param") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = Accent, alpha = 0.45f)
            drawCircle(color = Ink.copy(alpha = 0.6f), radius = 90f, center = Offset(size.width / 2f, size.height / 2f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDrawTextMeasurer() {
    Scene("drawText TextMeasurer") {
        val measurer = rememberTextMeasurer()
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawText(measurer, "CANVAS", topLeft = Offset(30f, 60f), style = TextStyle(color = Accent, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold))
            drawRect(color = Ink, topLeft = Offset(30f, 60f), size = Size(layout.size.width.toFloat(), 6f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeMeasureWidth() {
    Scene("measure() width bar") {
        val measurer = rememberTextMeasurer()
        Canvas(modifier = Modifier.fillMaxSize()) {
            val layout = measurer.measure(AnnotatedString("WIDE TEXT HERE"), TextStyle(color = Ink, fontSize = 30.sp))
            drawRect(color = Accent, topLeft = Offset(30f, 120f), size = Size(layout.size.width.toFloat(), 22f))
            drawText(measurer, "WIDE TEXT HERE", topLeft = Offset(30f, 60f), style = TextStyle(color = Ink, fontSize = 30.sp))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDrawTextLayoutResult() {
    Scene("drawText(textLayoutResult)") {
        val measurer = rememberTextMeasurer()
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawText(measurer, "LAYOUT", topLeft = Offset(40f, 80f), style = TextStyle(color = Accent, fontSize = 40.sp, fontWeight = FontWeight.Bold))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeLetterSpacing() {
    Scene("TextStyle letterSpacing") {
        val measurer = rememberTextMeasurer()
        Canvas(modifier = Modifier.fillMaxSize()) {
            val wide = measurer.measure(AnnotatedString("WIDE"), TextStyle(color = Accent, fontSize = 36.sp, letterSpacing = 14.sp))
            val tight = measurer.measure(AnnotatedString("WIDE"), TextStyle(color = Ink, fontSize = 36.sp))
            drawText(measurer, "WIDE", topLeft = Offset(30f, 60f), style = TextStyle(color = Accent, fontSize = 36.sp, letterSpacing = 14.sp))
            drawText(measurer, "WIDE", topLeft = Offset(30f, 160f), style = TextStyle(color = Ink, fontSize = 36.sp))
            drawRect(color = Ink, topLeft = Offset(30f, 140f), size = Size(wide.size.width.toFloat(), 4f))
            drawRect(color = Accent, topLeft = Offset(30f, 240f), size = Size(tight.size.width.toFloat(), 4f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeFontWeightsDrawText() {
    Scene("FontWeight variations") {
        val measurer = rememberTextMeasurer()
        Canvas(modifier = Modifier.fillMaxSize()) {
            val weights = listOf(FontWeight.W400, FontWeight.W700, FontWeight.W900)
            weights.forEachIndexed { index, weight ->
                drawText(measurer, "Peso $weight", topLeft = Offset(30f, 50f + index * 110f), style = TextStyle(color = Ink, fontSize = 34.sp, fontWeight = weight))
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeMaxLinesEllipsis() {
    Scene("drawText maxLines ellipsis") {
        val measurer = rememberTextMeasurer()
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawText(
                measurer,
                "ONE LINE ONLY PLEASE ELLIPSIS",
                topLeft = Offset(30f, 80f),
                style = TextStyle(color = Accent, fontSize = 30.sp),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                softWrap = false,
            )
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeFontFamiliesDrawText() {
    Scene("FontFamily variants") {
        val measurer = rememberTextMeasurer()
        Canvas(modifier = Modifier.fillMaxSize()) {
            val families = listOf(FontFamily.Monospace, FontFamily.Serif, FontFamily.SansSerif, FontFamily.Cursive)
            families.forEachIndexed { index, family ->
                drawText(
                    measurer,
                    family.toString(),
                    topLeft = Offset(30f, 50f + index * 100f),
                    style = TextStyle(color = listOf(Accent, Ink, Muted, Accent)[index], fontSize = 32.sp, fontFamily = family),
                )
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeRotationXCamera() {
    Scene("rotationX + cameraDistance") {
        Box(
            modifier = Modifier.fillMaxSize()
                .graphicsLayer { rotationX = 38f; cameraDistance = 12f * density }
                .background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "TILTED", color = Bg, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeModifierClip() {
    Scene("Modifier.clip shapes") {
        Column {
            Box(modifier = Modifier.size(150.dp).clip(CircleShape).background(Accent))
            Spacer(modifier = Modifier.height(20.dp))
            Box(modifier = Modifier.size(180.dp).clip(RoundedCornerShape(24.dp)).background(Muted))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeGraphicsLayerShapeClip() {
    Scene("graphicsLayer(shape,clip)") {
        Box(
            modifier = Modifier.size(170.dp)
                .graphicsLayer(shape = CircleShape, clip = true)
                .background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            Box(modifier = Modifier.size(90.dp).background(Ink))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeShadowElevation() {
    Scene("shadowElevation layer") {
        Box(
            modifier = Modifier.size(170.dp)
                .graphicsLayer { shadowElevation = 24f; shape = RoundedCornerShape(20.dp); clip = true }
                .background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "SHADOW", color = Bg, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeModifierShadow() {
    Scene("Modifier.shadow") {
        Box(
            modifier = Modifier.size(170.dp).shadow(18.dp, RoundedCornerShape(20.dp), clip = false)
                .background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "SHADOW", color = Bg, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}


@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeModifierBlur() {
    Scene("Modifier.blur") {
        Box(
            modifier = Modifier.size(170.dp).blur(10.dp).background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "BLUR?", color = Bg, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeGraphicsLayerParams() {
    Scene("graphicsLayer params form") {
        Box(
            modifier = Modifier.size(170.dp)
                .graphicsLayer(rotationZ = 24f, alpha = 0.65f, scaleX = 0.85f, scaleY = 0.85f)
                .background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "PARAMS", color = Bg, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDrawBehind() {
    Scene("drawBehind") {
        Box(
            modifier = Modifier.size(190.dp).drawBehind {
                drawCircle(color = Accent, radius = size.minDimension / 2f)
            },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "BEHIND", color = Bg, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDrawWithCache() {
    Scene("drawWithCache") {
        Box(
            modifier = Modifier.size(190.dp).drawWithCache {
                val radius = size.minDimension / 2.4f
                onDrawBehind {
                    drawCircle(color = Accent, radius = radius)
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "CACHED", color = Bg, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

private fun lambdaRadius(): Float {
    val transform: (Float) -> Float = { it * 2f }
    return transform(45f)
}

private data class Pt(val x: Float, val y: Float)

private enum class DotKind { ROUND, SQUARE }

private sealed class ProbeShape {
    data object Circle : ProbeShape()
    data class Square(val side: Float) : ProbeShape()
}

private fun Float.times2(): Float = this * 2f

private fun dotWithDefault(radius: Float = 60f): Float = radius

private fun dotsFromVararg(vararg radii: Float): Float = radii.sum()

private object ShapeMaker {
    fun radius(): Float = 55f
}

private class CompanionHost {
    companion object {
        const val COMPANION_RADIUS: Float = 70f
    }
}

private const val TOP_LEVEL_RADIUS: Float = 66f

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeLambdaParam() {
    Scene("lambda param") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Accent, radius = lambdaRadius(), center = Offset(size.width / 2f, size.height / 2f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDataClassDestructure() {
    Scene("data class destructure") {
        val (x, y) = Pt(150f, 150f)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Accent, radius = 70f, center = Offset(x, y))
            drawCircle(color = Ink, radius = 24f, center = Offset(x, y))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeEnumWhen() {
    Scene("enum + when") {
        val kind = DotKind.SQUARE
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (kind) {
                DotKind.ROUND -> drawCircle(color = Accent, radius = 90f, center = Offset(size.width / 2f, size.height / 2f))
                DotKind.SQUARE -> drawRect(color = Accent, topLeft = Offset(size.width / 2f - 90f, size.height / 2f - 90f), size = Size(180f, 180f))
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeSealedWhen() {
    Scene("sealed + when") {
        val shape: ProbeShape = ProbeShape.Square(120f)
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (shape) {
                ProbeShape.Circle -> drawCircle(color = Accent, radius = 90f, center = Offset(size.width / 2f, size.height / 2f))
                is ProbeShape.Square -> drawRect(color = Ink, topLeft = Offset(size.width / 2f - shape.side, size.height / 2f - shape.side), size = Size(shape.side * 2f, shape.side * 2f))
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeExtensionFn() {
    Scene("extension function") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Accent, radius = 40f.times2(), center = Offset(size.width / 2f, size.height / 2f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeDefaultParams() {
    Scene("default params") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Accent, radius = dotWithDefault(), center = Offset(size.width / 2f, size.height / 2f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeVararg() {
    Scene("vararg") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val total = dotsFromVararg(20f, 30f, 40f)
            drawCircle(color = Accent, radius = total, center = Offset(size.width / 2f, size.height / 2f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeListOps() {
    Scene("List map/filter/sumOf") {
        val total = listOf(10f, 20f, 30f, 40f).map { it * 2f }.filter { it > 30f }.sumOf { it.toDouble() }.toFloat()
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = Accent, topLeft = Offset(30f, 120f), size = Size(total * 2f, 60f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeMathFns() {
    Scene("kotlin.math functions") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val base = Offset(size.width / 2f, size.height / 2f)
            val r1 = sqrt(2500f)
            val r2 = (2f).pow(5f)
            val r3 = exp(3f) * 8f
            val r4 = ln(400f) * 8f
            val r5 = hypot(30f, 40f)
            val angle = atan2(40f, 40f)
            val radii = listOf(r1, r2, r3, r4, r5, r5 + angle * 10f, 30f + 20f * sin(1f), 30f + 20f * cos(1f), 50f)
            radii.forEachIndexed { index, radius ->
                val theta = index * 0.8f
                drawCircle(
                    color = if (index % 2 == 0) Accent else Ink,
                    radius = radius.coerceIn(10f, 120f),
                    center = Offset(base.x + 140f * cos(theta), base.y + 140f * sin(theta)),
                )
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeFloatDoubleArith() {
    Scene("Float vs Double arithmetic") {
        val d: Double = 0.1 + 0.2
        val f: Float = 0.1f + 0.2f
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Accent, radius = (d * 200.0).toFloat(), center = Offset(size.width * 0.3f, size.height / 2f))
            drawCircle(color = Ink, radius = f * 200f, center = Offset(size.width * 0.7f, size.height / 2f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeStringTemplate() {
    Scene("string templates") {
        val answer = 40 + 2
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Accent, radius = 30f + answer.toFloat(), center = Offset(size.width / 2f, size.height / 2f))
        }
        Text(text = "val=$answer", color = Ink, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeStringFormat() {
    Scene("String.format") {
        val text = String.format("%.1f", 3.14159)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Accent, radius = 70f, center = Offset(size.width / 2f, size.height / 2f))
        }
        Text(text = "fmt=[$text]", color = Ink, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeKotlinRandomSeeded() {
    Scene("kotlin.random Random(42)") {
        val random = Random(42)
        Canvas(modifier = Modifier.fillMaxSize()) {
            repeat(8) { index ->
                val x = 40f + index * 55f
                val r = 12f + random.nextFloat() * 40f
                drawCircle(color = if (index % 2 == 0) Accent else Ink, radius = r, center = Offset(x, size.height / 2f))
            }
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeMultiFileRef() {
    Scene("multi-file source-root") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Accent, radius = helperDotRadius(), center = Offset(size.width / 2f, size.height / 2f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeTopLevelVal() {
    Scene("top-level val") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Ink, radius = TOP_LEVEL_RADIUS, center = Offset(size.width / 2f, size.height / 2f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeObjectSingleton() {
    Scene("object singleton") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Accent, radius = ShapeMaker.radius(), center = Offset(size.width / 2f, size.height / 2f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeCompanionObject() {
    Scene("companion object") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Ink, radius = CompanionHost.COMPANION_RADIUS, center = Offset(size.width / 2f, size.height / 2f))
        }
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeToDoubleOrNullChain() {
    Scene("toDoubleOrNull chain") {
        val parsed = "68%".removeSuffix("%").replace(".", "").replace(",", ".").toDoubleOrNull()
        val radius = ((parsed ?: 0.0) * 2.0).toFloat().coerceIn(10f, 200f)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Accent, radius = radius, center = Offset(size.width / 2f, size.height / 2f))
            drawCircle(color = Ink, radius = 18f, center = Offset(size.width / 2f, size.height / 2f))
        }
        Text(text = "parsed=$parsed", color = Ink, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbePainterResource() {
    Scene("painterResource (expect fail)") {
        val painter = androidx.compose.ui.res.painterResource(0)
        androidx.compose.foundation.Image(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.size(140.dp),
        )
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeCustomFont() {
    Scene("custom font (expect fail)") {
        val family = androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(resId = 0))
        Text(text = "CustomFont", color = Ink, fontSize = 30.sp, fontFamily = family, fontWeight = FontWeight.ExtraBold)
    }
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun ProbeImageFromFile() {
    Scene("image from file (expect fail)") {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Muted, radius = 60f, center = Offset(size.width / 2f, size.height / 2f))
        }
        Text(text = "file image n/a", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
    }
}
