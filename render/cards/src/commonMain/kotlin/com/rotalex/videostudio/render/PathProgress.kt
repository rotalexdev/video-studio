package com.rotalex.videostudio.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import kotlin.math.sqrt

/**
 * The sub-path of [points] covered by [progress] (clamped 0..1):
 * whole segments plus the partial final segment. Pure geometry —
 * the deterministic stand-in for path-draw animations, so route
 * and underline reveals stay frame-exact without PathMeasure.
 */
internal fun partialPath(points: List<Offset>, progress: Float): Path {
    val path = Path()
    if (points.isNotEmpty()) {
        path.moveTo(points.first().x, points.first().y)
    }
    if (points.size > 1 && progress > 0f) {
        val total = pathLength(points)
        appendPartialSegments(path, points, total * progress.coerceIn(0f, 1f))
    }
    return path
}

private fun pathLength(points: List<Offset>): Float {
    var total = 0f
    for (segment in 1 until points.size) {
        total += segmentLength(points[segment - 1], points[segment])
    }
    return total
}

private fun segmentLength(from: Offset, to: Offset): Float {
    val lengthX = to.x - from.x
    val lengthY = to.y - from.y
    return kotlin.math.sqrt(lengthX * lengthX + lengthY * lengthY)
}

private fun appendPartialSegments(path: Path, points: List<Offset>, budget: Float) {
    var remaining = budget
    for (segment in 1 until points.size) {
        val from = points[segment - 1]
        val to = points[segment]
        val length = segmentLength(from, to)
        if (remaining >= length) {
            path.lineTo(to.x, to.y)
            remaining -= length
        } else {
            val fraction = if (length > 0f) remaining / length else 0f
            path.lineTo(from.x + (to.x - from.x) * fraction, from.y + (to.y - from.y) * fraction)
            break
        }
    }
}

