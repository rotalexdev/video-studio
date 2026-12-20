package com.rotalex.videostudio.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Numeric snapshots of the three DSL-rewritten cards, captured
 * from the pre-DSL choreography math (Anim expressions as they
 * were before the rewrite) at phases 0, 0.1, ..., 1.0 with
 * tolerance 1e-6. These tests must pass unchanged against the
 * old-math choreography functions and against their DSL-backed
 * replacements; the golden gate additionally proves the rendered
 * pixels did not move.
 */
class ChoreographySnapshotTest {
    private val tolerance: Float = 0.000001f
    private val phases: List<Float> = (0..10).map { step -> step / 10f }

    @Test
    fun barRiseChoreographySnapshot() {
        for (phase in phases) {
            val choreography = barRiseChoreography(phase, 5)
            assertEquals(setOf("bar.0", "bar.1", "bar.2", "bar.3", "bar.4"), choreography.keys)
            for (index in 0..4) {
                assertEquals(
                    Anim.easeOutCubic(phase),
                    choreography.getValue("bar.$index"),
                    tolerance,
                    "phase=$phase index=$index",
                )
            }
        }
        assertTrue(barRiseChoreography(0.5f, 0).isEmpty())
    }

    @Test
    fun checklistChoreographySnapshot() {
        for (phase in phases) {
            val choreography = checklistChoreography(phase, 4)
            assertEquals(setOf("check.0", "check.1", "check.2", "check.3"), choreography.keys)
            for (index in 0..3) {
                assertEquals(
                    Anim.eased(phase, index * 0.2f, index * 0.2f + 0.35f),
                    choreography.getValue("check.$index"),
                    tolerance,
                    "phase=$phase index=$index",
                )
            }
        }
    }

    @Test
    fun backPopChoreographySnapshot() {
        for (phase in phases) {
            val choreography = backPopChoreography(phase)
            assertEquals(setOf("pop", "scale", "wordAlpha", "subAlpha"), choreography.keys)
            val pop = Anim.easeOutBack(Anim.segment(phase, 0.1f, 0.7f))
            assertEquals(pop, choreography.getValue("pop"), tolerance, "pop phase=$phase")
            assertEquals(0.7f + 0.3f * pop, choreography.getValue("scale"), tolerance, "scale phase=$phase")
            assertEquals(
                Anim.segment(phase, 0f, 0.35f),
                choreography.getValue("wordAlpha"),
                tolerance,
                "wordAlpha phase=$phase",
            )
            assertEquals(
                Anim.segment(phase, 0.45f, 0.85f),
                choreography.getValue("subAlpha"),
                tolerance,
                "subAlpha phase=$phase",
            )
        }
    }
}
