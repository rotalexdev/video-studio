package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.StudioProject

const val MIN_ZOOM: Float = 0.25f
const val MAX_ZOOM: Float = 4f

/**
 * Editor state every studio client shares (PLAN §14.2): the
 * project being edited, cue selection, playhead, zoom, dirty
 * flag and the running job, with snapshot undo/redo. Pure Kotlin
 * with no platform APIs; persistence and rendering stay in the
 * platform clients and the server.
 */
data class StudioState(
    val project: StudioProject? = null,
    val selectedBeatId: String? = null,
    val playheadFrame: Int = 0,
    val zoom: Float = 1f,
    val dirty: Boolean = false,
    val jobId: String? = null,
    val undoStack: List<StudioProject> = emptyList(),
    val redoStack: List<StudioProject> = emptyList(),
) {
    fun load(project: StudioProject): StudioState = copy(
        project = project,
        selectedBeatId = project.cues.firstOrNull()?.beatId,
        playheadFrame = 0,
        zoom = 1f,
        dirty = false,
        jobId = null,
        undoStack = emptyList(),
        redoStack = emptyList(),
    )

    fun selectCue(beatId: String): StudioState {
        val current = project ?: return this
        if (current.cues.none { it.beatId == beatId }) return this
        return copy(selectedBeatId = beatId)
    }

    fun setPlayhead(frame: Int): StudioState = copy(playheadFrame = frame.coerceAtLeast(0))

    fun zoomIn(): StudioState = copy(zoom = (zoom * ZOOM_STEP).coerceAtMost(MAX_ZOOM))

    fun zoomOut(): StudioState = copy(zoom = (zoom / ZOOM_STEP).coerceAtLeast(MIN_ZOOM))

    /**
     * Applies an edit as one undoable step: the previous project
     * goes onto the undo stack, the redo stack clears, and the
     * state is dirty. A transform returning the same project (or a
     * state without a project) is a no-op.
     */
    fun editProject(transform: (StudioProject) -> StudioProject): StudioState {
        val current = project ?: return this
        val edited = transform(current)
        if (edited == current) return this
        return copy(
            project = edited,
            dirty = true,
            undoStack = undoStack + current,
            redoStack = emptyList(),
        )
    }

    fun editCueText(beatId: String, text: String): StudioState = editProject { current ->
        current.copy(
            cues = current.cues.map { cue ->
                if (cue.beatId == beatId) cue.copy(onText = text) else cue
            },
        )
    }

    /** Moves one cue so it starts at [newStart] (clamped by neighbors). */
    fun moveCue(beatId: String, newStart: Int): StudioState = editProject { current ->
        current.copy(cues = moveCueFrames(current.cues, beatId, newStart))
    }

    /** Resizes one cue from either edge (clamped, duration ≥ 1). */
    fun resizeCue(beatId: String, newStart: Int? = null, newEnd: Int? = null): StudioState =
        editProject { current ->
            current.copy(cues = resizeCueFrames(current.cues, beatId, newStart, newEnd))
        }

    fun undo(): StudioState {
        val current = project ?: return this
        val previous = undoStack.lastOrNull() ?: return this
        return copy(
            project = previous,
            dirty = true,
            undoStack = undoStack.dropLast(1),
            redoStack = redoStack + current,
        )
    }

    fun redo(): StudioState {
        val current = project ?: return this
        val next = redoStack.lastOrNull() ?: return this
        return copy(
            project = next,
            dirty = true,
            undoStack = undoStack + current,
            redoStack = redoStack.dropLast(1),
        )
    }

    fun markSaved(): StudioState = copy(dirty = false)

    fun withJob(jobId: String?): StudioState = copy(jobId = jobId)

    private companion object {
        const val ZOOM_STEP: Float = 1.25f
    }
}
