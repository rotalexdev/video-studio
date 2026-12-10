package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.Band
import com.rotalex.videostudio.core.domain.Recipe
import com.rotalex.videostudio.core.domain.StudioProject

const val MIN_ZOOM: Float = 0.25f
const val MAX_ZOOM: Float = 4f

/**
 * One undoable step: the full editable slice of the state
 * (project + theme + band), restored wholesale by undo/redo.
 */
data class StateSnapshot(
    val project: StudioProject,
    val themeAccount: String?,
    val bandEnabled: Boolean,
    val bandStyle: String,
    val bandGainDb: Double,
    val bandDuckDb: Double,
    val bandSfxDb: Double,
    val bandSfx: List<String>,
)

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
    val undoStack: List<StateSnapshot> = emptyList(),
    val redoStack: List<StateSnapshot> = emptyList(),
    val revision: Int = 0,
    val savedRevision: Int = 0,
    val themeAccount: String? = null,
    val bandEnabled: Boolean = false,
    val bandStyle: String = "percusion",
    val bandGainDb: Double = -18.0,
    val bandDuckDb: Double = -4.0,
    val bandSfxDb: Double = -12.0,
    val bandSfx: List<String> = listOf("hook", "cta"),
    val platform: String = "off",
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
        revision = 0,
        savedRevision = 0,
        themeAccount = project.account,
        bandEnabled = false,
        bandStyle = "percusion",
        bandGainDb = -18.0,
        bandDuckDb = -4.0,
        bandSfxDb = -12.0,
        bandSfx = listOf("hook", "cta"),
        platform = "off",
    )

    fun selectCue(beatId: String): StudioState {
        val current = project ?: return this
        if (current.cues.none { it.beatId == beatId }) return this
        return copy(selectedBeatId = beatId)
    }

    fun setPlayhead(frame: Int): StudioState = copy(playheadFrame = frame.coerceAtLeast(0))

    fun zoomIn(): StudioState = copy(zoom = (zoom * ZOOM_STEP).coerceAtMost(MAX_ZOOM))

    fun zoomOut(): StudioState = copy(zoom = (zoom / ZOOM_STEP).coerceAtLeast(MIN_ZOOM))

    private fun snapshot(): StateSnapshot? = project?.let {
        StateSnapshot(it, themeAccount, bandEnabled, bandStyle, bandGainDb, bandDuckDb, bandSfxDb, bandSfx)
    }

    private fun withSnapshot(snapshot: StateSnapshot): StudioState = copy(
        project = snapshot.project,
        themeAccount = snapshot.themeAccount,
        bandEnabled = snapshot.bandEnabled,
        bandStyle = snapshot.bandStyle,
        bandGainDb = snapshot.bandGainDb,
        bandDuckDb = snapshot.bandDuckDb,
        bandSfxDb = snapshot.bandSfxDb,
        bandSfx = snapshot.bandSfx,
    )

    /**
     * Applies an edit as one undoable step: the previous
     * snapshot goes onto the undo stack, the redo stack clears,
     * and the state is dirty. A transform returning the same
     * project (or a state without a project) is a no-op.
     */
    fun editProject(transform: (StudioProject) -> StudioProject): StudioState {
        val current = project ?: return this
        val edited = transform(current)
        if (edited == current) return this
        return copy(
            project = edited,
            dirty = true,
            undoStack = undoStack + snapshot()!!,
            redoStack = emptyList(),
            revision = revision + 1,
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

    /** Stacks [card] onto one cue (see [stackCardFrames]). */
    fun stackCard(beatId: String, card: String): StudioState = editProject { current ->
        current.copy(cues = stackCardFrames(current.cues, beatId, card))
    }

    /** Removes the first matching stacked card from one cue. */
    fun unstackCard(beatId: String, card: String): StudioState = editProject { current ->
        current.copy(cues = unstackCardFrames(current.cues, beatId, card))
    }

    /** Hides one cue so its frames render the quiet stage. */
    fun hideCue(beatId: String): StudioState = editProject { current ->
        current.copy(cues = setCueVisibleFrames(current.cues, beatId, visible = false))
    }

    /** Shows a hidden cue again on [screen]. */
    fun showCue(beatId: String, screen: String = "text/keyword-pop"): StudioState =
        editProject { current ->
            current.copy(cues = setCueVisibleFrames(current.cues, beatId, visible = true, restoreScreen = screen))
        }

    /** Duplicates one cue after itself and selects the copy. */
    fun duplicateCue(beatId: String): StudioState {
        val current = project ?: return this
        val before = current.cues.map { it.beatId }.toSet()
        val edited = editProject { proj ->
            proj.copy(cues = duplicateCueFrames(proj.cues, beatId))
        }
        val copyId = edited.project?.cues
            ?.map { it.beatId }
            ?.firstOrNull { it !in before }
            ?: return edited
        return edited.copy(selectedBeatId = copyId)
    }

    /** Deletes one cue; selection moves to the next remaining cue. */
    fun deleteCue(beatId: String): StudioState {
        val edited = editProject { current ->
            current.copy(cues = deleteCueFrames(current.cues, beatId))
        }
        if (edited.selectedBeatId != beatId) return edited
        val remaining = edited.project?.cues.orEmpty()
        val next = remaining.firstOrNull { it.beatId >= beatId } ?: remaining.lastOrNull()
        return edited.copy(selectedBeatId = next?.beatId)
    }

    fun undo(): StudioState {
        val current = snapshot() ?: return this
        val previous = undoStack.lastOrNull() ?: return this
        return withSnapshot(previous).copy(
            dirty = true,
            undoStack = undoStack.dropLast(1),
            redoStack = redoStack + current,
            revision = revision + 1,
        )
    }

    fun redo(): StudioState {
        val current = snapshot() ?: return this
        val next = redoStack.lastOrNull() ?: return this
        return withSnapshot(next).copy(
            dirty = true,
            undoStack = undoStack + snapshot()!!,
            redoStack = redoStack.dropLast(1),
            revision = revision + 1,
        )
    }

    /**
     * Marks the state saved up to [savedRevisionValue]: only a
     * completion for the current revision clears the dirty flag;
     * a stale completion leaves newer edits dirty.
     */
    fun markSaved(savedRevisionValue: Int = revision): StudioState = copy(
        dirty = savedRevisionValue < revision,
        savedRevision = maxOf(this.savedRevision, savedRevisionValue),
    )

    /** Enables or disables the soundtrack band (one undoable edit). */
    fun toggleBand(enabled: Boolean): StudioState {
        val current = project ?: return this
        if (enabled == bandEnabled) return this
        return copy(
            bandEnabled = enabled,
            dirty = true,
            revision = revision + 1,
            undoStack = undoStack + snapshot()!!,
            redoStack = emptyList(),
        )
    }

    /** Replaces the whole band config (one undoable edit). */
    fun setBand(band: Band): StudioState {
        val current = project ?: return this
        if (band.style == bandStyle && band.gainDb == bandGainDb &&
            band.duckDb == bandDuckDb && band.sfxDb == bandSfxDb && band.sfx == bandSfx
        ) {
            return this
        }
        return copy(
            bandStyle = band.style,
            bandGainDb = band.gainDb,
            bandDuckDb = band.duckDb,
            bandSfxDb = band.sfxDb,
            bandSfx = band.sfx,
            dirty = true,
            revision = revision + 1,
            undoStack = undoStack + snapshot()!!,
            redoStack = emptyList(),
        )
    }

    fun withJob(jobId: String?): StudioState = copy(jobId = jobId)

    /**
     * Selects the preview platform overlay. View preference:
     * unknown ids are rejected and the switch itself is neither
     * dirty nor undoable (it is not part of the saved project).
     */
    fun setPlatform(id: String): StudioState {
        if (id != "off" && id !in PLATFORM_ZONES) return this
        return copy(platform = id)
    }

    /**
     * Applies a whole account recipe as ONE undoable edit:
     * retimed/stacked frames plus the recipe's theme account.
     */
    fun applyRecipe(recipe: Recipe): StudioState {
        val edited = editProject { current ->
            current.copy(cues = applyRecipeFrames(current.cues, recipe))
        }
        return edited.copy(themeAccount = recipe.name)
    }

    /** Switches only the preview theme account (undoable). */
    fun setThemeAccount(account: String): StudioState {
        val current = project ?: return this
        if (account == themeAccount) return this
        return copy(
            themeAccount = account,
            dirty = true,
            revision = revision + 1,
            undoStack = undoStack + snapshot()!!,
            redoStack = emptyList(),
        )
    }

    private companion object {
        const val ZOOM_STEP: Float = 1.25f
    }
}
