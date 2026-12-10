package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.Band
import com.rotalex.videostudio.core.domain.StudioProject
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class SoundtrackBandTest {

    @Test
    fun loopIsDeterministicAndSeedSensitive() {
        val a = generateBandLoop(seed = 42, style = "percusion")
        val b = generateBandLoop(seed = 42, style = "percusion")
        val other = generateBandLoop(seed = 43, style = "percusion")

        assertEquals(a.toList(), b.toList())
        assertFalse(a.toList() == other.toList())
        assertEquals(8 * 24_000, a.size)
    }

    @Test
    fun stylesDifferAndUnknownFallsBackToPercusion() {
        val percusion = generateBandLoop(seed = 7, style = "percusion")
        val pulse = generateBandLoop(seed = 7, style = "pulse")
        val unknown = generateBandLoop(seed = 7, style = "no-existe")

        assertFalse(percusion.toList() == pulse.toList())
        assertEquals(percusion.toList(), unknown.toList())
    }

    @Test
    fun loopIsPeakNormalized() {
        val samples = generateBandLoop(seed = 99, style = "pulse")
        val peak = samples.maxOf { abs(it.toInt()) }

        assertTrue(peak in 28_000..32_767, "peak was $peak")
    }

    @Test
    fun levelConversionsMatchDbMath() {
        val band = Band(gainDb = -18.0, duckDb = -4.0, sfxDb = -12.0)

        assertEquals(10.0.pow(-18.0 / 20), bandGainLinear(band), 1e-9)
        assertEquals(10.0.pow(-4.0 / 20), duckGainLinear(band), 1e-9)
        assertEquals(10.0.pow(-12.0 / 20), sfxGainLinear(band), 1e-9)
    }

    @Test
    fun loopSeedIsStablePerAccountAndStyle() {
        val a = loopSeedFor("riqueza_mental", "percusion")
        val b = loopSeedFor("riqueza_mental", "percusion")
        val other = loopSeedFor("riqueza_mental", "pulse")

        assertEquals(a, b)
        assertFalse(a == other)
    }

    @Test
    fun toggleAndSetBandAreUndoableEdits() {
        val project = StudioProject(
            id = "demo",
            name = "Demo",
            account = "riqueza_mental",
            cues = listOf(
                com.rotalex.videostudio.core.domain.SceneCue(
                    beatId = "a",
                    onScreen = "text/keyword-pop",
                    onText = "A",
                    startFrame = 0,
                    endFrame = 59,
                ),
            ),
        )
        val loaded = StudioState().load(project)
        assertFalse(loaded.bandEnabled)

        val on = loaded.toggleBand(true)
        assertTrue(on.bandEnabled)
        assertTrue(on.dirty)

        val configured = on.setBand(Band(style = "pulse", gainDb = -12.0))
        assertEquals("pulse", configured.bandStyle)
        assertEquals(-12.0, configured.bandGainDb)

        val undone = configured.undo()
        assertEquals("percusion", undone.bandStyle)
        assertTrue(undone.bandEnabled)

        val undoneAll = undone.undo()
        assertFalse(undoneAll.bandEnabled)
    }
}
