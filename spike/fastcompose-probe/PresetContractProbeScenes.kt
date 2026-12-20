package com.rotalex.videostudio.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SmokeBg = Color(0xFF1A0F0D)
private val SmokeInk = Color(0xFFF5E9E2)
private val SmokeAccent = Color(0xFFF08A80)

private fun smokeScene(): Scene = Scene(
    slug = "smoke",
    account = "demo",
    themeAccount = "demo",
    cues = listOf(
        SceneCue(
            beatId = "veil",
            onScreen = "transition/fade-veil",
            onText = "",
            stack = emptyList(),
            startFrame = 0,
            endFrame = 29,
            continuityKey = "run",
        ),
        SceneCue(
            beatId = "ring",
            onScreen = "data/progress-ring",
            onText = "",
            stack = emptyList(),
            startFrame = 30,
            endFrame = 59,
            params = mapOf(
                "percent" to CardParamValue(kind = "int", intValue = 42),
                "label" to CardParamValue(kind = "text", textValue = "typed ring"),
            ),
            continuityKey = "run",
        ),
        SceneCue(
            beatId = "poll",
            onScreen = "narrative/poll-chips",
            onText = "",
            stack = emptyList(),
            startFrame = 60,
            endFrame = 89,
            params = mapOf(
                "title" to CardParamValue(kind = "text", textValue = "where does it go?"),
                "options" to CardParamValue(
                    kind = "pairs",
                    pairLabels = listOf("Delivery", "Food"),
                    pairValues = listOf(68, 32),
                ),
            ),
            continuityKey = "run",
        ),
    ),
)

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun PresetSmokeCrossfade() {
    SceneRenderer.render(scene = smokeScene(), frameIndex = 35, registry = CardRegistry, palette = CardPalette.Default)
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun PresetSmokePoll() {
    SceneRenderer.render(scene = smokeScene(), frameIndex = 75, registry = CardRegistry, palette = CardPalette.Default)
}

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun PresetSmokeVariants() {
    val params = mapOf(
        "text" to CardParamValue(kind = "text", textValue = "hello"),
        "int" to CardParamValue(kind = "int", intValue = 42),
        "float" to CardParamValue(kind = "float", floatValue = 1.5f),
        "bool" to CardParamValue(kind = "bool", boolValue = true),
        "texts" to CardParamValue(kind = "texts", textList = listOf("a", "b", "c")),
        "ints" to CardParamValue(kind = "ints", intList = listOf(7, 8, 9)),
        "pairs" to CardParamValue(
            kind = "pairs",
            pairLabels = listOf("Delivery", "Food"),
            pairValues = listOf(68, 32),
        ),
    )
    val textValue = when (params["text"]?.kind) {
        "text" -> params["text"]?.textValue
        else -> null
    }
    val intValue = when (params["int"]?.kind) {
        "int" -> params["int"]?.intValue
        else -> null
    }
    val floatValue = when (params["float"]?.kind) {
        "float" -> params["float"]?.floatValue
        else -> null
    }
    val boolValue = when (params["bool"]?.kind) {
        "bool" -> params["bool"]?.boolValue
        else -> null
    }
    val textsValue = when (params["texts"]?.kind) {
        "texts" -> params["texts"]?.textList
        else -> null
    }
    val intsValue = when (params["ints"]?.kind) {
        "ints" -> params["ints"]?.intList
        else -> null
    }
    val pairsValue = when (params["pairs"]?.kind) {
        "pairs" -> params["pairs"]?.pairLabels?.size
        else -> null
    }
    val missingValue = when (params["absent"]?.kind) {
        "text" -> params["absent"]?.textValue
        else -> "absent-null"
    }
    Box(modifier = Modifier.fillMaxSize().background(SmokeBg).padding(20.dp)) {
        Column {
            Text(text = "mirror variants", color = SmokeInk, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(18.dp))
            Text(text = "text=[" + textValue + "]", color = SmokeAccent, fontSize = 20.sp)
            Text(text = "int=[" + intValue + "]", color = SmokeAccent, fontSize = 20.sp)
            Text(text = "float=[" + floatValue + "]", color = SmokeAccent, fontSize = 20.sp)
            Text(text = "bool=[" + boolValue + "]", color = SmokeAccent, fontSize = 20.sp)
            Text(text = "texts=[" + textsValue + "]", color = SmokeAccent, fontSize = 20.sp)
            Text(text = "ints=[" + intsValue + "]", color = SmokeAccent, fontSize = 20.sp)
            Text(text = "pairs=" + pairsValue, color = SmokeAccent, fontSize = 20.sp)
            Text(text = "missing=[" + missingValue + "]", color = SmokeAccent, fontSize = 20.sp)
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(color = SmokeAccent, radius = 14f, center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f))
            }
        }
    }
}
