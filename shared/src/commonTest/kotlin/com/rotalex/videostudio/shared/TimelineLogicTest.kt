package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.StudioProject
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class TimelineLogicTest {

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
        cue("c", 120, 179),
    )

    @Test
    fun cueAtFrameFindsContainingCue() {
        assertEquals("a", cueAtFrame(cues, 0)?.beatId)
        assertEquals("b", cueAtFrame(cues, 60)?.beatId)
        assertEquals("c", cueAtFrame(cues, 179)?.beatId)
        assertNull(cueAtFrame(cues, 180))
        assertNull(cueAtFrame(emptyList(), 0))
    }

    @Test
    fun frameAtXConvertsAndClamps() {
        assertEquals(0, frameAtX(0f, 10f))
        assertEquals(5, frameAtX(55f, 10f))
        assertEquals(0, frameAtX(-20f, 10f))
        assertEquals(0, frameAtX(55f, 0f))
    }

    @Test
    fun moveCuePreservesDurationAndClampsBetweenNeighbors() {
        val moved = moveCueFrames(cues, "b", 70)

        assertEquals(70, moved[1].startFrame)
        assertEquals(129, moved[1].endFrame)

        val clampedLow = moveCueFrames(cues, "b", -50)
        assertEquals(60, clampedLow[1].startFrame)

        val clampedHigh = moveCueFrames(cues, "b", 500)
        assertEquals(500, clampedHigh[1].startFrame)
        assertEquals(560, clampedHigh[2].startFrame)

        val firstClamped = moveCueFrames(cues, "a", -10)
        assertEquals(0, firstClamped[0].startFrame)
    }

    @Test
    fun resizeCueClampsToNeighborsAndKeepsDurationAtLeastOne() {
        val grown = resizeCueFrames(cues, "a", newEnd = 59)
        assertEquals(59, grown[0].endFrame)

        val shrunk = resizeCueFrames(cues, "b", newStart = 100)
        assertEquals(100, shrunk[1].startFrame)
        assertEquals(119, shrunk[1].endFrame)

        val tooFar = resizeCueFrames(cues, "b", newStart = 500)
        assertEquals(119, tooFar[1].startFrame)

        val inverted = resizeCueFrames(cues, "b", newStart = 130, newEnd = 90)
        assertTrue(inverted[1].startFrame <= inverted[1].endFrame)
    }

    @Test
    fun hitTestDistinguishesMoveAndEdges() {
        // ppf = 10px/frame: a=[0,599] b=[600,1199] c=[1200,1799]
        assertEquals(TimelineHit.Move, hitTestTimeline(cues, 300f, 10f, 12f).second)
        assertEquals(TimelineHit.ResizeStart, hitTestTimeline(cues, 605f, 10f, 12f).second)
        assertEquals("b", hitTestTimeline(cues, 605f, 10f, 12f).first?.beatId)
        assertEquals(TimelineHit.ResizeEnd, hitTestTimeline(cues, 1195f, 10f, 12f).second)
        assertEquals(TimelineHit.None, hitTestTimeline(cues, 5000f, 10f, 12f).second)
    }

    @Test
    fun stateOpsMoveResizeAndUndo() {
        val project = StudioProject(
            id = "demo",
            name = "Demo",
            account = "riqueza_mental",
            cues = cues,
        )
        val loaded = StudioState().load(project)

        val moved = loaded.moveCue("b", 70)
        assertEquals(70, moved.project?.cues?.get(1)?.startFrame)
        assertTrue(moved.dirty)

        val resized = moved.resizeCue("a", newEnd = 30)
        assertEquals(30, resized.project?.cues?.first()?.endFrame)

        val undone = resized.undo()
        assertEquals(59, undone.project?.cues?.first()?.endFrame)
    }
}
