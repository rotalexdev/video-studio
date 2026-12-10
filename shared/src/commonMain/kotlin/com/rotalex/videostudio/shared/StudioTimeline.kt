package com.rotalex.videostudio.shared

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.rotalex.videostudio.core.domain.SceneCue
import kotlin.math.abs

/** Where a timeline pointer landed relative to a cue bar. */
enum class TimelineHit {
    None,
    Move,
    ResizeStart,
    ResizeEnd,
}

/** The first cue containing [frame], or null outside every cue. */
fun cueAtFrame(cues: List<SceneCue>, frame: Int): SceneCue? =
    cues.firstOrNull { frame in it.startFrame..it.endFrame }

/** Converts an x pixel offset to a frame index (clamped at 0). */
fun frameAtX(xPx: Float, pxPerFrame: Float): Int {
    if (pxPerFrame <= 0f) return 0
    return (xPx / pxPerFrame).toInt().coerceAtLeast(0)
}

/**
 * Hit-tests a timeline x position: the cue under it and whether
 * the pointer is on its body (move) or within [edgeTolerancePx]
 * of either edge (resize).
 */
fun hitTestTimeline(
    cues: List<SceneCue>,
    xPx: Float,
    pxPerFrame: Float,
    edgeTolerancePx: Float,
): Pair<SceneCue?, TimelineHit> {
    if (pxPerFrame <= 0f) return null to TimelineHit.None
    val cue = cueAtFrame(cues, frameAtX(xPx, pxPerFrame)) ?: return null to TimelineHit.None
    val startPx = cue.startFrame * pxPerFrame
    val endPx = (cue.endFrame + 1) * pxPerFrame
    val hit = when {
        abs(xPx - startPx) <= edgeTolerancePx -> TimelineHit.ResizeStart
        abs(xPx - endPx) <= edgeTolerancePx -> TimelineHit.ResizeEnd
        else -> TimelineHit.Move
    }
    return cue to hit
}

/**
 * Moves one cue preserving its duration, clamped at the
 * previous cue's end; every following cue ripples by the same
 * delta so sequential beats never overlap.
 */
fun moveCueFrames(cues: List<SceneCue>, beatId: String, newStart: Int): List<SceneCue> {
    val sorted = cues.sortedBy { it.startFrame }
    val index = sorted.indexOfFirst { it.beatId == beatId }
    if (index < 0) return cues
    val cue = sorted[index]
    val minStart = (sorted.getOrNull(index - 1)?.endFrame ?: -1) + 1
    val clamped = maxOf(newStart, minStart)
    val delta = clamped - cue.startFrame
    if (delta == 0) return cues
    return cues.map { existing ->
        val position = sorted.indexOfFirst { it.beatId == existing.beatId }
        if (position >= index) {
            existing.copy(
                startFrame = existing.startFrame + delta,
                endFrame = existing.endFrame + delta,
            )
        } else {
            existing
        }
    }
}

/**
 * Resizes one cue from either edge with duration >= 1. The
 * start edge clamps between the previous end and its own end;
 * the end edge has no upper neighbor clamp because following
 * cues ripple by the same delta.
 */
fun resizeCueFrames(
    cues: List<SceneCue>,
    beatId: String,
    newStart: Int? = null,
    newEnd: Int? = null,
): List<SceneCue> {
    val sorted = cues.sortedBy { it.startFrame }
    val index = sorted.indexOfFirst { it.beatId == beatId }
    if (index < 0) return cues
    val cue = sorted[index]
    val minStart = (sorted.getOrNull(index - 1)?.endFrame ?: -1) + 1
    val start = (newStart ?: cue.startFrame).coerceIn(minStart, cue.endFrame)
    val end = maxOf(newEnd ?: cue.endFrame, start)
    val deltaEnd = end - cue.endFrame
    return cues.map { existing ->
        val position = sorted.indexOfFirst { it.beatId == existing.beatId }
        when {
            existing.beatId == beatId -> existing.copy(startFrame = start, endFrame = end)
            position > index -> existing.copy(
                startFrame = existing.startFrame + deltaEnd,
                endFrame = existing.endFrame + deltaEnd,
            )
            else -> existing
        }
    }
}

/**
 * Adds [card] to the end of one cue's stack. Blank cards and
 * unknown beats are no-ops; duplicates are allowed.
 */
fun stackCardFrames(cues: List<SceneCue>, beatId: String, card: String): List<SceneCue> {
    if (card.isBlank()) return cues
    if (cues.none { it.beatId == beatId }) return cues
    return cues.map { cue ->
        if (cue.beatId == beatId) cue.copy(stack = cue.stack + card) else cue
    }
}

/** Removes the first matching stack entry from one cue. */
fun unstackCardFrames(cues: List<SceneCue>, beatId: String, card: String): List<SceneCue> {
    if (cues.none { it.beatId == beatId }) return cues
    return cues.map { cue ->
        if (cue.beatId == beatId) {
            cue.copy(stack = cue.stack.toMutableList().apply { remove(card) })
        } else {
            cue
        }
    }
}

/**
 * Shows or hides one cue: hidden cues carry `onScreen = null`
 * (the renderer draws the quiet stage for their frames), shown
 * cues carry [restoreScreen].
 */
fun setCueVisibleFrames(
    cues: List<SceneCue>,
    beatId: String,
    visible: Boolean,
    restoreScreen: String = "text/keyword-pop",
): List<SceneCue> = cues.map { cue ->
    if (cue.beatId != beatId) {
        cue
    } else if (visible) {
        cue.copy(onScreen = cue.onScreen ?: restoreScreen)
    } else {
        cue.copy(onScreen = null)
    }
}

/**
 * Duplicates one cue right after itself with a unique
 * `<beatId>-copy` id; following cues ripple by the copied
 * duration so the timeline stays packed.
 */
fun duplicateCueFrames(cues: List<SceneCue>, beatId: String): List<SceneCue> {
    val sorted = cues.sortedBy { it.startFrame }
    val index = sorted.indexOfFirst { it.beatId == beatId }
    if (index < 0) return cues
    val source = sorted[index]
    val duration = source.endFrame - source.startFrame + 1
    val takenIds = cues.map { it.beatId }.toSet()
    var candidate = "$beatId-copy"
    var suffix = 2
    while (candidate in takenIds) {
        candidate = "$beatId-copy-$suffix"
        suffix++
    }
    val copy = source.copy(
        beatId = candidate,
        startFrame = source.endFrame + 1,
        endFrame = source.endFrame + duration,
    )
    return cues.flatMap { cue ->
        val position = sorted.indexOfFirst { it.beatId == cue.beatId }
        when {
            cue.beatId == beatId -> listOf(cue, copy)
            position > index -> listOf(
                cue.copy(
                    startFrame = cue.startFrame + duration,
                    endFrame = cue.endFrame + duration,
                ),
            )
            else -> listOf(cue)
        }
    }
}

/** Deletes one cue; following cues shift back by its duration. */
fun deleteCueFrames(cues: List<SceneCue>, beatId: String): List<SceneCue> {
    val sorted = cues.sortedBy { it.startFrame }
    val index = sorted.indexOfFirst { it.beatId == beatId }
    if (index < 0) return cues
    val removed = sorted[index]
    val duration = removed.endFrame - removed.startFrame + 1
    return cues.filter { it.beatId != beatId }.map { cue ->
        val position = sorted.indexOfFirst { it.beatId == cue.beatId }
        if (position > index) {
            cue.copy(
                startFrame = cue.startFrame - duration,
                endFrame = cue.endFrame - duration,
            )
        } else {
            cue
        }
    }
}

/**
 * The shared timeline strip: one bar per cue, a playhead line,
 * tap-to-seek, drag-to-move and edge-drag resize. All edits flow
 * through `onStateChange` using the pure frame functions above.
 */
@Composable
fun StudioTimeline(
    state: StudioState,
    onStateChange: (StudioState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cues = state.project?.cues.orEmpty().sortedBy { it.startFrame }
    val totalFrames = maxOf(cues.maxOfOrNull { it.endFrame } ?: 0, state.playheadFrame) + 1
    val currentState by rememberUpdatedState(state)
    var dragBase by remember { mutableStateOf(state) }
    var dragStartX by remember { mutableStateOf(0f) }
    var dragMoved by remember { mutableStateOf(false) }
    var dragMode by remember { mutableStateOf(TimelineHit.None) }
    var dragBeatId by remember { mutableStateOf<String?>(null) }

    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val outline = MaterialTheme.colorScheme.outline
    val errorColor = MaterialTheme.colorScheme.error

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp),
    ) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val pxPerFrame = if (totalFrames > 0) widthPx / totalFrames else 1f
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(cues, totalFrames) {
                    val edgeTolerancePx = 10.dp.toPx()
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragBase = currentState
                            dragStartX = offset.x
                            dragMoved = false
                            val (cue, hit) = hitTestTimeline(cues, offset.x, pxPerFrame, edgeTolerancePx)
                            dragBeatId = cue?.beatId
                            dragMode = hit
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            if (abs(change.position.x - dragStartX) > 4f) {
                                dragMoved = true
                            }
                            val beatId = dragBeatId
                            if (beatId != null && dragMoved) {
                                val targetFrame = frameAtX(change.position.x, pxPerFrame)
                                val startFrameAtDrag = frameAtX(dragStartX, pxPerFrame)
                                val base = dragBase
                                val updated = when (dragMode) {
                                    TimelineHit.Move -> {
                                        val cue = base.project?.cues?.firstOrNull { it.beatId == beatId }
                                        if (cue != null) {
                                            base.moveCue(beatId, cue.startFrame + (targetFrame - startFrameAtDrag))
                                        } else {
                                            base
                                        }
                                    }
                                    TimelineHit.ResizeStart -> base.resizeCue(beatId, newStart = targetFrame)
                                    TimelineHit.ResizeEnd -> base.resizeCue(beatId, newEnd = targetFrame)
                                    TimelineHit.None -> base
                                }
                                onStateChange(updated)
                            }
                        },
                        onDragEnd = {
                            if (!dragMoved) {
                                val frame = frameAtX(dragStartX, pxPerFrame)
                                val base = dragBase
                                val cue = base.project?.cues?.firstOrNull {
                                    frame in it.startFrame..it.endFrame
                                }
                                onStateChange(
                                    (if (cue != null) base.selectCue(cue.beatId) else base)
                                        .setPlayhead(frame),
                                )
                            }
                            dragMode = TimelineHit.None
                            dragBeatId = null
                        },
                    )
                },
        ) {
            val barTop = size.height * 0.25f
            val barHeight = size.height * 0.5f
            cues.forEach { cue ->
                val x = cue.startFrame * pxPerFrame
                val w = ((cue.endFrame - cue.startFrame + 1) * pxPerFrame).coerceAtLeast(4f)
                val selected = cue.beatId == state.selectedBeatId
                drawRect(
                    color = if (selected) primaryContainer else surfaceVariant,
                    topLeft = Offset(x, barTop),
                    size = Size(w, barHeight),
                )
                drawRect(
                    color = if (selected) primary else outline,
                    topLeft = Offset(x, barTop),
                    size = Size(w, barHeight),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
                )
            }
            val playheadX = state.playheadFrame * pxPerFrame
            drawLine(
                color = errorColor,
                start = Offset(playheadX, 0f),
                end = Offset(playheadX, size.height),
                strokeWidth = 3f,
            )
            // Selection accent under the selected bar.
            cues.firstOrNull { it.beatId == state.selectedBeatId }?.let { cue ->
                val x = cue.startFrame * pxPerFrame
                val w = ((cue.endFrame - cue.startFrame + 1) * pxPerFrame).coerceAtLeast(4f)
                drawRect(
                    color = primary,
                    topLeft = Offset(x, barTop + barHeight),
                    size = Size(w, 4f),
                )
            }
            if (cues.isEmpty()) {
                drawRect(
                    color = Color.Transparent,
                    topLeft = Offset(0f, barTop),
                    size = Size(size.width, barHeight),
                )
            }
        }
    }
}
