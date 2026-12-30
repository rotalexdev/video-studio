package com.rotalex.videostudio.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Preview(widthDp = 270, heightDp = 480)
@Composable
private fun MetaballsDiagCenters() {
    val params =
        MetaballsParams(
            seed = 7L,
            balls = 5,
            radius = 0.16f,
            speed = 1f,
            threshold = 0.55f,
        )
    val centers = Metaballs.ballCenters(params, 0.5f, 5)
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF271816))) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            var index = 0
            while (index * 3 < centers.size) {
                drawCircle(
                    color = Color.Red,
                    radius = 30.dp.toPx(),
                    center = Offset(centers[index * 3] * size.width, centers[index * 3 + 1] * size.height),
                )
                index++
            }
            val fieldValue = Metaballs.field(params, 0.5f, 0.5f, 0.5f)
            drawCircle(
                color = Color.Green,
                radius = (10f + fieldValue * 40f).dp.toPx(),
                center = Offset(size.width / 2f, size.height / 2f),
            )
            val contours = Metaballs.contours(params, 0.5f)
            var ci = 0
            while (ci < contours.size) {
                val contour = contours[ci]
                if (contour.size >= 4) {
                    var pi = 0
                    while (pi < contour.size) {
                        drawCircle(
                            color = Color.Cyan,
                            radius = 2.dp.toPx(),
                            center = Offset(contour[pi] * size.width, contour[pi + 1] * size.height),
                        )
                        pi += 2
                    }
                }
                ci++
            }
        }
    }
}
