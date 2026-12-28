package com.rotalex.videostudio.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.rotalex.videostudio.core.domain.CardParamValue as DomainCardParamValue

class GenerativePatternTest {
    private val defaults =
        GenerativeParams(
            seed = GenerativePattern.DEFAULT_SEED,
            mode = GenerativePattern.DEFAULT_MODE,
            density = GenerativePattern.DEFAULT_DENSITY,
            speed = GenerativePattern.DEFAULT_SPEED,
            steps = GenerativePattern.DEFAULT_STEPS,
        )

    @Test
    fun sameStepSamePixelsAdjacentStepDiffers() {
        val steps = 12
        val phaseA = 0.26f
        val phaseB = 0.33f
        assertEquals(
            GenerativePattern.quantizedPhase(phaseA, steps),
            GenerativePattern.quantizedPhase(phaseB, steps),
            0f,
        )
        for (mode in GenerativeMode.entries) {
            val params = defaults.copy(mode = mode)
            val insideA = GenerativePattern.marks(params, phaseA)
            val insideB = GenerativePattern.marks(params, phaseB)
            assertTrue(insideA.contentEquals(insideB), "mode $mode intra-step drift")
            val nextStep = GenerativePattern.marks(params, phaseA + 1f / steps)
            assertFalse(insideA.contentEquals(nextStep), "mode $mode did not advance a step")
        }
    }

    @Test
    fun sameQuantizedPhaseTwiceAndAnyCallOrderIdentical() {
        val first = GenerativePattern.marks(defaults, 0.42f)
        val second = GenerativePattern.marks(defaults, 0.42f)
        assertTrue(first.contentEquals(second))
        GenerativePattern.marks(defaults.copy(mode = GenerativeMode.HALFTONE), 0.9f)
        GenerativePattern.marks(defaults, 0.1f)
        val after = GenerativePattern.marks(defaults, 0.42f)
        assertTrue(first.contentEquals(after))
    }

    @Test
    fun frameZeroIsComposed() {
        for (mode in GenerativeMode.entries) {
            val params = defaults.copy(mode = mode)
            val marks = GenerativePattern.marks(params, 0f)
            assertTrue(marks.isNotEmpty(), "mode $mode empty at frame 0")
            assertTrue(marks.any { it != 0f }, "mode $mode all-zero at frame 0")
            val markAlpha =
                if (mode == GenerativeMode.HALFTONE) GenerativePattern.DOT_ALPHA else GenerativePattern.LINE_ALPHA
            assertTrue(markAlpha > 0f && markAlpha <= 0.22f)
        }
    }

    @Test
    fun markCountIsCappedAtMaxDensity() {
        val maxed =
            GenerativeParams(
                seed = 7L,
                mode = GenerativeMode.HALFTONE,
                density = GenerativePattern.MAX_DENSITY,
                speed = GenerativePattern.MAX_SPEED,
                steps = GenerativePattern.MAX_STEPS,
            )
        val marks = GenerativePattern.marks(maxed, 0.5f)
        assertEquals(GenerativePattern.markCount(maxed.mode, maxed.density) * 3, marks.size)
        assertTrue(
            GenerativePattern.markCount(maxed.mode, maxed.density) <= GenerativePattern.MAX_MARKS,
            "mark count exceeds declared cap",
        )
        assertEquals(0, GenerativePattern.markCount(GenerativeMode.MOIRE, 0))
    }

    @Test
    fun resolverClampsTypedParamsAndRejectsBadModeToDefault() {
        val bare = generativeCue(emptyMap())
        val resolvedDefaults = CardParamResolvers.resolveGenerative(bare, emptyMap())
        assertEquals(GenerativePattern.DEFAULT_SEED, resolvedDefaults.seed)
        assertEquals(GenerativePattern.DEFAULT_MODE, resolvedDefaults.mode)
        assertEquals(GenerativePattern.DEFAULT_DENSITY, resolvedDefaults.density)
        assertEquals(GenerativePattern.DEFAULT_SPEED, resolvedDefaults.speed, 0f)
        assertEquals(GenerativePattern.DEFAULT_STEPS, resolvedDefaults.steps)

        val typed =
            generativeCue(
                mapOf(
                    "seed" to CardParamValue(kind = "int", intValue = -9),
                    "mode" to CardParamValue(kind = "text", textValue = "bogus"),
                    "density" to CardParamValue(kind = "int", intValue = 999),
                    "speed" to CardParamValue(kind = "float", floatValue = 99f),
                    "steps" to CardParamValue(kind = "int", intValue = 999),
                ),
            )
        val clamped = CardParamResolvers.resolveGenerative(typed, emptyMap())
        assertEquals(0L, clamped.seed)
        assertEquals(GenerativePattern.DEFAULT_MODE, clamped.mode)
        assertEquals(GenerativePattern.MAX_DENSITY, clamped.density)
        assertEquals(GenerativePattern.MAX_SPEED, clamped.speed, 0f)
        assertEquals(GenerativePattern.MAX_STEPS, clamped.steps)

        val underflow =
            generativeCue(
                mapOf(
                    "mode" to CardParamValue(kind = "text", textValue = "grid"),
                    "density" to CardParamValue(kind = "int", intValue = -3),
                    "speed" to CardParamValue(kind = "float", floatValue = -1f),
                    "steps" to CardParamValue(kind = "int", intValue = 0),
                ),
            )
        val floored = CardParamResolvers.resolveGenerative(underflow, emptyMap())
        assertEquals(GenerativeMode.GRID, floored.mode)
        assertEquals(0, floored.density)
        assertEquals(GenerativePattern.MIN_SPEED, floored.speed, 0f)
        assertEquals(1, floored.steps)
    }

    @Test
    fun resolverLegacyNaNInfiniteAndSeedHygiene() {
        val bare = generativeCue(emptyMap())
        val legacy =
            mapOf(
                "seed" to "-123456789",
                "speed" to "NaN",
                "density" to "999",
                "steps" to "0",
                "mode" to "halftone",
            )
        val resolved = CardParamResolvers.resolveGenerative(bare, legacy)
        assertEquals(0L, resolved.seed)
        assertEquals(GenerativePattern.DEFAULT_SPEED, resolved.speed, 0f)
        assertEquals(GenerativePattern.MAX_DENSITY, resolved.density)
        assertEquals(1, resolved.steps)
        assertEquals(GenerativeMode.HALFTONE, resolved.mode)

        val infinite = CardParamResolvers.resolveGenerative(bare, mapOf("speed" to "Infinity"))
        assertEquals(GenerativePattern.DEFAULT_SPEED, infinite.speed, 0f)

        val badMode = CardParamResolvers.resolveGenerative(bare, mapOf("mode" to "bogus"))
        assertEquals(GenerativePattern.DEFAULT_MODE, badMode.mode)
    }

    @Test
    fun previewParamsMatchModelDefaults() {
        val spec =
            com.rotalex.videostudio.core.engine.render.CardRegistry
                .find("bg/generative-pattern")
                ?: throw AssertionError("missing bg/generative-pattern spec")
        val seed = spec.previewParams["seed"] as DomainCardParamValue.IntValue
        val mode = spec.previewParams["mode"] as DomainCardParamValue.Text
        val density = spec.previewParams["density"] as DomainCardParamValue.IntValue
        val speed = spec.previewParams["speed"] as DomainCardParamValue.FloatValue
        val steps = spec.previewParams["steps"] as DomainCardParamValue.IntValue
        assertEquals(GenerativePattern.DEFAULT_SEED, seed.value.toLong())
        assertEquals(GenerativePattern.DEFAULT_MODE.wireName, mode.value)
        assertEquals(GenerativePattern.DEFAULT_DENSITY, density.value)
        assertEquals(GenerativePattern.DEFAULT_SPEED, speed.value, 0f)
        assertEquals(GenerativePattern.DEFAULT_STEPS, steps.value)
    }

    private fun generativeCue(params: Map<String, CardParamValue>): SceneCue =
        SceneCue(
            beatId = "beat",
            onScreen = "bg/generative-pattern",
            onText = "",
            startFrame = 0,
            endFrame = 89,
            params = params,
        )
}
