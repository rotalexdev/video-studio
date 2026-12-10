package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.StudioProject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class AutosaveControllerTest {

    private fun project(name: String) = StudioProject(
        id = "demo",
        name = name,
        account = "riqueza_mental",
        cues = listOf(
            SceneCue(
                beatId = "a",
                onScreen = "text/keyword-pop",
                onText = name,
                startFrame = 0,
                endFrame = 59,
            ),
        ),
    )

    @Test
    fun revisionsTrackEditsAndStaleSaves() {
        val loaded = StudioState().load(project("one"))
        assertEquals(0, loaded.revision)
        assertEquals(0, loaded.savedRevision)
        assertFalse(loaded.dirty)

        val edited = loaded.editCueText("a", "two")
        assertEquals(1, edited.revision)
        assertTrue(edited.dirty)

        val editedTwice = edited.editCueText("a", "three")
        assertEquals(2, editedTwice.revision)

        val savedStale = editedTwice.markSaved(1)
        assertTrue(savedStale.dirty)
        assertEquals(0, savedStale.savedRevision)

        val saved = editedTwice.markSaved(2)
        assertFalse(saved.dirty)
        assertEquals(2, saved.savedRevision)

        assertEquals(3, editedTwice.undo().revision)
    }

    @Test
    fun debouncedSavesCoalesceBurstEdits() = runTest {
        val saved = mutableListOf<String>()
        val controller = AutosaveController(
            save = { proj -> saved += proj.cues.first().onText; proj },
            debounceMillis = 500,
            scope = backgroundScope,
        )

        controller.submit(project("one").let { StudioState().load(it).editCueText("a", "two") })
        advanceTimeBy(200)
        controller.submit(
            StudioState().load(project("one")).editCueText("a", "two").editCueText("a", "three"),
        )
        advanceTimeBy(499)
        runCurrent()
        assertEquals(emptyList(), saved)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("three"), saved)
    }

    @Test
    fun saveInFlightCoalescesToOneFollowUp() = runTest {
        val saved = mutableListOf<String>()
        var releaseSave: (() -> Unit)? = null
        val controller = AutosaveController(
            save = { proj ->
                saved += proj.cues.first().onText
                delay(1_000)
                proj
            },
            debounceMillis = 100,
            scope = backgroundScope,
        )

        val first = StudioState().load(project("one")).editCueText("a", "two")
        controller.submit(first)
        advanceTimeBy(100)
        runCurrent()

        val second = first.editCueText("a", "three")
        controller.submit(second)
        val third = second.editCueText("a", "four")
        controller.submit(third)

        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf("two", "four"), saved)
    }

    @Test
    fun cleanStatesNeverSaveAndFlushForcesSave() = runTest {
        val saved = mutableListOf<String>()
        val controller = AutosaveController(
            save = { proj -> saved += proj.cues.first().onText; proj },
            debounceMillis = 100,
            scope = backgroundScope,
        )

        controller.submit(StudioState().load(project("one")))
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(emptyList(), saved)

        val flushed = controller.flushNow(
            StudioState().load(project("one")).editCueText("a", "two"),
        )
        assertEquals("two", flushed.project?.cues?.first()?.onText)
        assertEquals(listOf("two"), saved)
    }

    @Test
    fun failedSavesReportAndStayDirty() = runTest {
        val errors = mutableListOf<String>()
        val controller = AutosaveController(
            save = { throw IllegalStateException("server down") },
            debounceMillis = 100,
            scope = backgroundScope,
            onError = { errors += it.message.orEmpty() },
        )

        val state = StudioState().load(project("one")).editCueText("a", "two")
        controller.submit(state)
        advanceTimeBy(200)
        runCurrent()

        assertEquals(listOf("server down"), errors)
        assertTrue(state.markSaved(0).dirty)
    }

}
