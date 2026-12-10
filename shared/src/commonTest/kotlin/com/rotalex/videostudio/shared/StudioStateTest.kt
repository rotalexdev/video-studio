package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.StudioProject
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class StudioStateTest {

    private fun project(name: String = "Demo") = StudioProject(
        id = "demo",
        name = name,
        account = "riqueza_mental",
        cues = listOf(
            SceneCue(
                beatId = "definicion",
                onScreen = "narrative/definition-card",
                onText = "EL 92",
                startFrame = 0,
                endFrame = 59,
            ),
            SceneCue(
                beatId = "porque",
                onScreen = "text/keyword-pop",
                onText = "NO ES CAPACIDAD",
                startFrame = 60,
                endFrame = 119,
            ),
        ),
    )

    @Test
    fun loadResetsSelectionPlayheadDirtyAndHistory() {
        val dirty = StudioState().load(project()).editCueText("definicion", "EL 93")
        val loaded = dirty.load(project("Fresh"))

        assertEquals("Fresh", loaded.project?.name)
        assertEquals("definicion", loaded.selectedBeatId)
        assertEquals(0, loaded.playheadFrame)
        assertFalse(loaded.dirty)
        assertTrue(loaded.undoStack.isEmpty())
        assertTrue(loaded.redoStack.isEmpty())
        assertEquals(null, loaded.jobId)
    }

    @Test
    fun selectCueOnlyAcceptsKnownBeats() {
        val state = StudioState().load(project())

        assertEquals("porque", state.selectCue("porque").selectedBeatId)
        assertEquals("definicion", state.selectCue("missing").selectedBeatId)
        assertEquals(StudioState(), StudioState().selectCue("definicion"))
    }

    @Test
    fun playheadClampsAtZeroAndZoomClamps() {
        val state = StudioState().load(project())

        assertEquals(0, state.setPlayhead(-10).playheadFrame)
        assertEquals(42, state.setPlayhead(42).playheadFrame)
        assertEquals(4f, generateSequence(state) { it.zoomIn() }.take(30).last().zoom)
        assertEquals(0.25f, generateSequence(state) { it.zoomOut() }.take(30).last().zoom)
    }

    @Test
    fun editCueTextPushesUndoAndSetsDirty() {
        val state = StudioState().load(project()).editCueText("porque", "NUEVO TEXTO")

        assertEquals("NUEVO TEXTO", state.project?.cues?.get(1)?.onText)
        assertTrue(state.dirty)
        assertEquals(1, state.undoStack.size)
        assertEquals("EL 92", state.undoStack.single().project.cues.first().onText)
    }

    @Test
    fun editingUnknownBeatOrUnchangedProjectIsANoOp() {
        val state = StudioState().load(project())

        assertEquals(state, state.editCueText("missing", "X"))
        assertEquals(state, state.editProject { it })
        assertEquals(state, state.undo())
        assertEquals(state, state.redo())
    }

    @Test
    fun undoRedoRoundTripAndNewEditClearsRedo() {
        val edited = StudioState().load(project()).editCueText("definicion", "EL 93")
        val undone = edited.undo()
        assertEquals("EL 92", undone.project?.cues?.first()?.onText)
        assertEquals(1, undone.redoStack.size)

        val redone = undone.redo()
        assertEquals("EL 93", redone.project?.cues?.first()?.onText)

        val branched = undone.editCueText("definicion", "EL 94")
        assertEquals("EL 94", branched.project?.cues?.first()?.onText)
        assertTrue(branched.redoStack.isEmpty())
        assertEquals(branched, branched.redo())
    }

    @Test
    fun markSavedAndWithJobUpdateOnlyTheirFields() {
        val state = StudioState().load(project()).editCueText("definicion", "EL 93")

        assertFalse(state.markSaved().dirty)
        assertEquals("job-1", state.withJob("job-1").jobId)
        assertEquals(null, state.withJob("job-1").withJob(null).jobId)
    }
}
