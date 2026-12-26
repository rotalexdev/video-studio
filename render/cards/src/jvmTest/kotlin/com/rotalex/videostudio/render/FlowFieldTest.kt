package com.rotalex.videostudio.render

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.rotalex.videostudio.core.domain.CardParamValue as DomainCardParamValue

class FlowFieldTest {
    @Test
    fun sameInputsGiveIdenticalTrails() {
        val first = FlowField.trails(7L, 24, 1.6f, 1f, 0.5f)
        val second = FlowField.trails(7L, 24, 1.6f, 1f, 0.5f)
        assertTrailsEqual(first, second)
    }

    @Test
    fun callOrderDoesNotChangeTrails() {
        val fresh = FlowField.trails(42L, 24, 1.6f, 1f, 0.25f)
        FlowField.trails(42L, 24, 1.6f, 1f, 1f)
        FlowField.trails(42L, 24, 1.6f, 1f, 0.6f)
        FlowField.trails(9L, 10, 3f, 2f, 0.25f)
        val after = FlowField.trails(42L, 24, 1.6f, 1f, 0.25f)
        assertTrailsEqual(fresh, after)
    }

    @Test
    fun respawnTrailsStayBoundedFiniteAndFadeIn() {
        val maxPoints = (FlowField.TRAIL_SEGMENTS + 1) * 2
        var minPoints = Int.MAX_VALUE
        var maxSeen = 0
        var phaseStep = 0
        while (phaseStep <= 10) {
            val phase = phaseStep / 10f
            val trails =
                FlowField.trails(
                    FlowField.DEFAULT_SEED,
                    FlowField.DEFAULT_DENSITY,
                    FlowField.DEFAULT_SCALE,
                    FlowField.DEFAULT_SPEED,
                    phase,
                )
            assertEquals(FlowField.DEFAULT_DENSITY, trails.size, "phase $phase")
            for (trail in trails) {
                assertTrue(trail.points.size >= 2, "empty trail at phase $phase")
                assertTrue(trail.points.size % 2 == 0, "odd point count at phase $phase")
                assertTrue(trail.points.size <= maxPoints, "overlong trail at phase $phase")
                assertTrue(trail.fadeIn > 0f && trail.fadeIn <= 1f, "fadeIn ${trail.fadeIn}")
                for (value in trail.points) {
                    assertTrue(value.isFinite(), "non-finite coordinate $value")
                    assertTrue(abs(value) < 2f, "runaway coordinate $value at phase $phase")
                }
                minPoints = minOf(minPoints, trail.points.size)
                maxSeen = maxOf(maxSeen, trail.points.size)
            }
            phaseStep++
        }
        assertEquals(2, minPoints, "no spawn-only trail observed across phases")
        assertEquals(maxPoints, maxSeen, "no full-length trail observed across phases")
    }

    @Test
    fun densityAndParamsAreClampedToDeclaredRanges() {
        val capped = FlowField.trails(7L, 600, 1.6f, 1f, 0.5f)
        assertEquals(FlowField.MAX_PARTICLES, capped.size)
        val empty = FlowField.trails(7L, -3, 1.6f, 1f, 0.5f)
        assertTrue(empty.isEmpty())
        val extreme = FlowField.trails(7L, 24, 100f, 100f, 1f)
        for (trail in extreme) {
            for (value in trail.points) {
                assertTrue(value.isFinite(), "non-finite coordinate $value with extreme params")
            }
        }
    }

    @Test
    fun resolverHonorsTypedLegacyDefaultPrecedence() {
        val bare = flowFieldCue(emptyMap())
        val defaults = CardParamResolvers.resolveFlowField(bare, emptyMap())
        assertEquals(FlowField.DEFAULT_SEED, defaults.seed)
        assertEquals(FlowField.DEFAULT_DENSITY, defaults.density)
        assertEquals(FlowField.DEFAULT_SCALE, defaults.scale, 0f)
        assertEquals(FlowField.DEFAULT_SPEED, defaults.speed, 0f)

        val legacy =
            mapOf("seed" to "99", "density" to "5", "scale" to "2.5", "speed" to "0.5")
        val fromLegacy = CardParamResolvers.resolveFlowField(bare, legacy)
        assertEquals(99L, fromLegacy.seed)
        assertEquals(5, fromLegacy.density)
        assertEquals(2.5f, fromLegacy.scale, 0f)
        assertEquals(0.5f, fromLegacy.speed, 0f)

        val typed =
            flowFieldCue(
                mapOf(
                    "seed" to CardParamValue(kind = "int", intValue = 42),
                    "density" to CardParamValue(kind = "int", intValue = 501),
                    "scale" to CardParamValue(kind = "float", floatValue = 3.5f),
                ),
            )
        val resolved = CardParamResolvers.resolveFlowField(typed, legacy)
        assertEquals(42L, resolved.seed)
        assertEquals(FlowField.MAX_PARTICLES, resolved.density)
        assertEquals(3.5f, resolved.scale, 0f)
        assertEquals(0.5f, resolved.speed, 0f)
    }

    @Test
    fun legacyDensityClampsToParamMax() {
        val bare = flowFieldCue(emptyMap())
        val resolved = CardParamResolvers.resolveFlowField(bare, mapOf("density" to "500"))
        assertEquals(100, resolved.density)
        assertEquals(FlowField.MAX_PARTICLES, resolved.density)
    }

    @Test
    fun previewParamsMatchModelDefaults() {
        val spec =
            com.rotalex.videostudio.core.engine.render.CardRegistry
                .find("bg/flow-field")
                ?: throw AssertionError("missing bg/flow-field spec")
        val seed = spec.previewParams["seed"] as DomainCardParamValue.IntValue
        val density = spec.previewParams["density"] as DomainCardParamValue.IntValue
        val scale = spec.previewParams["scale"] as DomainCardParamValue.FloatValue
        val speed = spec.previewParams["speed"] as DomainCardParamValue.FloatValue
        assertEquals(FlowField.DEFAULT_SEED, seed.value.toLong())
        assertEquals(FlowField.DEFAULT_DENSITY, density.value)
        assertEquals(FlowField.DEFAULT_SCALE, scale.value, 0f)
        assertEquals(FlowField.DEFAULT_SPEED, speed.value, 0f)
    }

    private fun flowFieldCue(params: Map<String, CardParamValue>): SceneCue =
        SceneCue(
            beatId = "beat",
            onScreen = "bg/flow-field",
            onText = "",
            startFrame = 0,
            endFrame = 89,
            params = params,
        )

    @Test
    fun permTableOverloadsMatchSeedOverloads() {
        val seed = 42L
        val table = Noise.permTable(seed)
        assertEquals(256, table.size)
        for ((x, y) in listOf(0.31f to 0.47f, 1.23f to -2.71f, -3.17f to 4.09f)) {
            assertEquals(Noise.noise2(seed, x, y), Noise.noise2(table, x, y), 0f)
        }
        assertEquals(
            Noise.noise3(seed, 0.31f, 0.47f, 0.83f),
            Noise.noise3(table, 0.31f, 0.47f, 0.83f),
            0f,
        )
    }

    private fun assertTrailsEqual(
        expected: List<FlowTrail>,
        actual: List<FlowTrail>,
    ) {
        assertEquals(expected.size, actual.size)
        for (index in expected.indices) {
            assertTrue(expected[index].points.contentEquals(actual[index].points), "trail $index points")
            assertEquals(expected[index].fadeIn, actual[index].fadeIn, 0f, "trail $index fadeIn")
            assertEquals(expected[index].useAccent, actual[index].useAccent, "trail $index role")
        }
    }
}
