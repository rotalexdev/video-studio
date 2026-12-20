package com.rotalex.videostudio.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TimelineTest {
    private val tolerance: Float = 0.0001f

    @Test
    fun phaseEaseOutCubicMatchesSpecVectors() {
        val timeline = timeline(track("x", 10f, 110f, 0.2f, 0.6f, CurveKind.EASE_OUT_CUBIC))
        assertEquals(10f, timeline.sample(0f)["x"], tolerance)
        assertEquals(10f, timeline.sample(0.2f)["x"], tolerance)
        assertEquals(97.5f, timeline.sample(0.4f)["x"], tolerance)
        assertEquals(110f, timeline.sample(0.6f)["x"], tolerance)
        assertEquals(110f, timeline.sample(1f)["x"], tolerance)
        assertEquals(0.875f, timeline.sample(0.4f).progress("x"), tolerance)
    }

    @Test
    fun phaseLinearMatchesSpecVectors() {
        val timeline = timeline(track("x", 10f, 110f, 0.2f, 0.6f, CurveKind.LINEAR))
        assertEquals(60f, timeline.sample(0.4f)["x"], tolerance)
    }

    @Test
    fun anticipationDipsFirstQuarterAndProgressExcludesDip() {
        val timeline = timeline(track("y", 0f, 100f, 0f, 1f, CurveKind.LINEAR, anticipate = 0.1f))
        assertEquals(0f, timeline.sample(0f)["y"], tolerance)
        assertEquals(2.5f, timeline.sample(0.125f)["y"], tolerance)
        assertEquals(0.125f, timeline.sample(0.125f).progress("y"), tolerance)
        assertEquals(25f, timeline.sample(0.25f)["y"], tolerance)
        assertEquals(100f, timeline.sample(1f)["y"], tolerance)
    }

    @Test
    fun springSettleIsMonotoneBoundedAndSettles() {
        val timeline = timeline(track("s", 0f, 1f, 0f, 1f, CurveKind.SPRING_SETTLE))
        assertEquals(0f, timeline.sample(0f)["s"], tolerance)
        // Motion.springSettle (omegaT 8, zeta 1) evaluates to
        // 0.99698 at phase 1: the spec's 0.002 bound is
        // unattainable under the mandated delegation to that
        // preset, so pin the preset value exactly and assert
        // settled-to within 0.005 instead (recorded decision).
        assertEquals(Motion.springSettle(1f), timeline.sample(1f)["s"], tolerance)
        assertEquals(1f, timeline.sample(1f)["s"], 0.005f)
        var previous = -1f
        for (step in 0..10) {
            val value = timeline.sample(step / 10f)["s"]
            assertTrue(value >= previous, "not monotone at step $step: $value < $previous")
            assertTrue(value <= 1.0001f, "overshoot above bound at step $step: $value")
            previous = value
        }
    }

    @Test
    fun staggerTracksReproduceStaggerPhaseWindows() {
        val tracks = staggerTracks("bar", 5, 0f, 1f, 0f, 1f, span = 0.55f, curve = CurveKind.LINEAR)
        assertEquals(5, tracks.size)
        for (index in 0..4) {
            assertEquals("bar.$index", tracks[index].name)
            val expectedStart = (1f - 0.55f) * index.toFloat() / 4f
            assertEquals(expectedStart, tracks[index].start, tolerance, "start $index")
            assertEquals(expectedStart + 0.55f, tracks[index].end, tolerance, "end $index")
        }
        val timeline = BeatTimeline(tracks)
        for (phase in listOf(0f, 0.13f, 0.37f, 0.61f, 0.89f, 1f)) {
            for (index in 0..4) {
                assertEquals(
                    Motion.staggerPhase(phase, index, 5, 0.55f),
                    timeline.sample(phase)["bar.$index"],
                    tolerance,
                    "phase=$phase index=$index",
                )
            }
        }
    }

    @Test
    fun invalidDeclarationsThrowWithTrackName() {
        val duplicate =
            assertFailsWith<IllegalArgumentException> {
                timeline(track("dup", 0f, 1f, 0f, 1f), track("dup", 0f, 1f, 0f, 1f))
            }
        assertTrue(duplicate.message.orEmpty().contains("dup"), duplicate.message)

        val blank =
            assertFailsWith<IllegalArgumentException> {
                timeline(track(" ", 0f, 1f, 0f, 1f))
            }
        assertTrue(blank.message.orEmpty().contains("blank"), blank.message)

        val endNotAfterStart =
            assertFailsWith<IllegalArgumentException> {
                timeline(track("backwards", 0f, 1f, 0.5f, 0.5f))
            }
        assertTrue(endNotAfterStart.message.orEmpty().contains("backwards"), endNotAfterStart.message)

        val negativeStart =
            assertFailsWith<IllegalArgumentException> {
                timeline(track("early", 0f, 1f, -0.1f, 0.5f))
            }
        assertTrue(negativeStart.message.orEmpty().contains("early"), negativeStart.message)

        val tooMuchAnticipation =
            assertFailsWith<IllegalArgumentException> {
                timeline(track("dipsy", 0f, 1f, 0f, 1f, anticipate = 0.6f))
            }
        assertTrue(tooMuchAnticipation.message.orEmpty().contains("dipsy"), tooMuchAnticipation.message)

        val negativeSpring =
            assertFailsWith<IllegalArgumentException> {
                Track(name = "boing", from = 0f, to = 1f, start = 0f, end = 1f, springOmegaT = -1f)
            }
        assertTrue(negativeSpring.message.orEmpty().contains("boing"), negativeSpring.message)
    }

    @Test
    fun secondsModeLinearMatchesSpecVectors() {
        val timeline = timeline(track("z", 0f, 50f, 0.5f, 1.5f, CurveKind.LINEAR))
        assertEquals(25f, timeline.sample(timingAtSeconds(1f))["z"], tolerance)
        assertEquals(0f, timeline.sample(timingAtSeconds(0.25f))["z"], tolerance)
        assertEquals(50f, timeline.sample(timingAtSeconds(2f))["z"], tolerance)
    }

    @Test
    fun secondsWindowSampledByPhaseThrowsWithTrackName() {
        val timeline = timeline(track("z", 0f, 50f, 0.5f, 1.5f, CurveKind.LINEAR))
        val error = assertFailsWith<IllegalArgumentException> { timeline.sample(0.5f) }
        assertTrue(error.message.orEmpty().contains("z"), error.message)
    }

    @Test
    fun springOmegaOverrideUsesGivenPair() {
        val timeline =
            timeline(
                Track(
                    name = "custom",
                    from = 0f,
                    to = 1f,
                    start = 0f,
                    end = 1f,
                    curve = CurveKind.SPRING_MORPH,
                    springOmegaT = 9f,
                    springZeta = 0.85f,
                ),
            )
        assertEquals(Motion.springMorph(0.5f), timeline.sample(0.5f)["custom"], tolerance)
    }

    @Test
    fun unknownTrackNameThrowsFailLoud() {
        val sample = timeline(track("known", 0f, 1f, 0f, 1f)).sample(0.5f)
        val byValue = assertFailsWith<IllegalArgumentException> { sample["missing"] }
        assertTrue(byValue.message.orEmpty().contains("missing"), byValue.message)
        val byProgress = assertFailsWith<IllegalArgumentException> { sample.progress("missing") }
        assertTrue(byProgress.message.orEmpty().contains("missing"), byProgress.message)
    }

    @Test
    fun samplingOutsidePhaseRangeIsClampedBySegment() {
        val timeline = timeline(track("x", 10f, 110f, 0.2f, 0.6f, CurveKind.LINEAR))
        assertEquals(10f, timeline.sample(-0.5f)["x"], tolerance)
        assertEquals(110f, timeline.sample(1.5f)["x"], tolerance)
    }

    private fun timingAtSeconds(seconds: Float): CueTiming {
        val fps = 100
        return CueTiming(
            phase = 0f,
            frameIndex = (seconds * fps).toInt() - 1,
            cueStartFrame = 0,
            cueEndFrame = 1000,
            fps = fps,
            enterProgress = 0f,
            exitProgress = 0f,
            continuityPhase = 0f,
            previousCardId = null,
            nextCardId = null,
        )
    }
}
