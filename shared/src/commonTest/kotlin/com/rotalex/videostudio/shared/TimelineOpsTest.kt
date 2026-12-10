package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.StudioProject
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class TimelineOpsTest {

    private fun cue(beatId: String, start: Int, end: Int, text: String = beatId) = SceneCue(
        beatId = beatId,
        onScreen = "text/keyword-pop",
        onText = text,
        startFrame = start,
        endFrame = end,
    )

    private val cues = listOf(
        cue("a", 0, 59),
        cue("b", 60, 119),
    )

    @Test
    fun stackAndUnstackCards() {
        val stacked = stackCardFrames(cues, "a", "host/follow-cta")

        assertEquals(listOf("host/follow-cta"), stacked[0].stack)
        val twice = stackCardFrames(stacked, "a", "host/follow-cta")
        assertEquals(2, twice[0].stack.size)

        val unstacked = unstackCardFrames(twice, "a", "host/follow-cta")
        assertEquals(listOf("host/follow-cta"), unstacked[0].stack)

        assertEquals(cues, stackCardFrames(cues, "a", "  "))
        assertEquals(cues, stackCardFrames(cues, "missing", "host/follow-cta"))
        assertEquals(cues, unstackCardFrames(cues, "a", "nope"))
    }

    @Test
    fun hideAndShowCue() {
        val hidden = setCueVisibleFrames(cues, "a", visible = false)

        assertNull(hidden[0].onScreen)
        assertEquals("text/keyword-pop", hidden[1].onScreen)

        val shown = setCueVisibleFrames(hidden, "a", visible = true)
        assertEquals("text/keyword-pop", shown[0].onScreen)
    }

    @Test
    fun duplicateRipplesFollowingCuesAndUniquesIds() {
        val duplicated = duplicateCueFrames(cues, "a")

        assertEquals(listOf("a", "a-copy", "b"), duplicated.map { it.beatId })
        assertEquals(60, duplicated[1].startFrame)
        assertEquals(119, duplicated[1].endFrame)
        assertEquals(120, duplicated[2].startFrame)
        assertEquals(179, duplicated[2].endFrame)

        val again = duplicateCueFrames(duplicated, "a")
        assertEquals("a-copy-2", again[1].beatId)
        assertEquals(cues, duplicateCueFrames(cues, "missing"))
    }

    @Test
    fun deleteCollapsesFollowingCues() {
        val deleted = deleteCueFrames(cues, "a")

        assertEquals(listOf("b"), deleted.map { it.beatId })
        assertEquals(0, deleted[0].startFrame)
        assertEquals(59, deleted[0].endFrame)
        assertEquals(cues, deleteCueFrames(cues, "missing"))
    }

    @Test
    fun stateOpsAreUndoableAndManageSelection() {
        val project = StudioProject(
            id = "demo",
            name = "Demo",
            account = "riqueza_mental",
            cues = cues,
        )
        val loaded = StudioState().load(project).selectCue("b")

        val stacked = loaded.stackCard("b", "host/follow-cta")
        assertEquals(listOf("host/follow-cta"), stacked.project?.cues?.get(1)?.stack)
        assertTrue(stacked.dirty)

        val hidden = stacked.hideCue("b")
        assertNull(hidden.project?.cues?.get(1)?.onScreen)

        val duplicated = hidden.duplicateCue("b")
        assertEquals("b-copy", duplicated.selectedBeatId)
        assertEquals(3, duplicated.project?.cues?.size)

        val deleted = duplicated.deleteCue("b-copy")
        assertEquals(listOf("a", "b"), deleted.project?.cues?.map { it.beatId })
        assertEquals("b", deleted.selectedBeatId)

        val undone = deleted.undo()
        assertEquals(3, undone.project?.cues?.size)
    }
}
