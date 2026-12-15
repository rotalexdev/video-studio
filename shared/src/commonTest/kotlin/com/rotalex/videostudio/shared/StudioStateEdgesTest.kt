package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.Band
import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.StudioProject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudioStateEdgesTest {
    private fun loaded(): StudioState {
        val cueA =
            SceneCue(
                beatId = "a",
                onScreen = "text/keyword-pop",
                onText = "a",
                startFrame = 0,
                endFrame = 29,
            )
        val cueB =
            SceneCue(
                beatId = "b",
                onScreen = "text/keyword-pop",
                onText = "b",
                startFrame = 30,
                endFrame = 59,
            )
        val cueC =
            SceneCue(
                beatId = "c",
                onScreen = "text/keyword-pop",
                onText = "c",
                startFrame = 60,
                endFrame = 89,
            )
        val project =
            StudioProject(
                id = "demo",
                name = "Demo",
                account = "demo",
                cues = listOf(cueA, cueB, cueC),
            )
        return StudioState().load(project)
    }

    @Test
    fun zoomStepsAreMultiplicativeQuarters() {
        val state = loaded()

        assertEquals(1.25f, state.zoomIn().zoom, 1e-6f)
        assertEquals(1.5625f, state.zoomIn().zoomIn().zoom, 1e-6f)
        assertEquals(0.8f, state.zoomOut().zoom, 1e-6f)
        assertEquals(0.64f, state.zoomOut().zoomOut().zoom, 1e-6f)
    }

    @Test
    fun deletingSelectedMiddleCueMovesSelectionForward() {
        val state = loaded().selectCue("b").deleteCue("b")

        assertEquals("c", state.selectedBeatId)
        val remaining = state.project?.cues.orEmpty()
        assertEquals(listOf("a", "c"), remaining.map { it.beatId })
    }

    @Test
    fun deletingUnselectedCueKeepsSelection() {
        val state = loaded().selectCue("b").deleteCue("a")

        assertEquals("b", state.selectedBeatId)
    }

    @Test
    fun deletingOnlyCueClearsSelection() {
        val only =
            SceneCue(
                beatId = "only",
                onScreen = "text/keyword-pop",
                onText = "only",
                startFrame = 0,
                endFrame = 29,
            )
        val single =
            StudioState().load(
                StudioProject(
                    id = "demo",
                    name = "Demo",
                    account = "demo",
                    cues = listOf(only),
                ),
            )

        val state = single.deleteCue("only")

        assertNull(state.selectedBeatId)
        val remaining = state.project?.cues.orEmpty()
        assertTrue(remaining.isEmpty())
    }

    @Test
    fun opsWithoutProjectAreNoOps() {
        val empty = StudioState()

        assertEquals(empty, empty.undo())
        assertEquals(empty, empty.redo())
        assertEquals(empty, empty.selectCue("x"))
        assertEquals(empty, empty.duplicateCue("x"))
        assertEquals(empty, empty.deleteCue("x"))
        assertEquals(empty, empty.toggleBand(true))
        assertEquals(empty, empty.setBand(Band(style = "pad")))
        assertEquals(empty, empty.setThemeAccount("otra"))
        assertEquals(empty, empty.editCueText("x", "texto"))
    }

    @Test
    fun bandNoOpsDoNotDirtyOrPushUndo() {
        val state = loaded()

        val toggled = state.toggleBand(false)
        val banded = state.setBand(Band())

        assertEquals(state, toggled)
        assertEquals(state, banded)
        assertEquals(0, toggled.revision)
        assertTrue(toggled.undoStack.isEmpty())
    }

    @Test
    fun undoRedoOnEmptyStacksReturnTheSameState() {
        val state = loaded()

        assertEquals(state, state.undo())
        assertEquals(state, state.redo())
    }

    @Test
    fun showCueRestoresTheDefaultScreenAfterHide() {
        val hidden = loaded().hideCue("b")
        val shown = hidden.showCue("b")
        val reshown = hidden.showCue("b", screen = "host/lower-third")

        val shownCues = shown.project?.cues
        val shownCue = shownCues?.first { it.beatId == "b" }
        val reshownCues = reshown.project?.cues
        val reshownCue = reshownCues?.first { it.beatId == "b" }
        assertEquals("text/keyword-pop", shownCue?.onScreen)
        assertEquals("host/lower-third", reshownCue?.onScreen)
    }
}
