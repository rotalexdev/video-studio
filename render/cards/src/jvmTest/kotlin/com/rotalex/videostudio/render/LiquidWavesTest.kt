package com.rotalex.videostudio.render

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.rotalex.videostudio.core.domain.CardParamValue as DomainCardParamValue

class LiquidWavesTest {
    private val defaults =
        LiquidParams(
            seed = LiquidWaves.DEFAULT_SEED,
            level = LiquidWaves.DEFAULT_LEVEL,
            layers = LiquidWaves.DEFAULT_LAYERS,
            speed = LiquidWaves.DEFAULT_SPEED,
            amplitude = LiquidWaves.DEFAULT_AMPLITUDE,
        )

    @Test
    fun samePhaseTwiceGivesIdenticalPoints() {
        val first = LiquidWaves.layerPoints(defaults, 1, 0.5f)
        val second = LiquidWaves.layerPoints(defaults, 1, 0.5f)
        assertTrue(first.contentEquals(second))
        assertEquals(
            LiquidWaves.surfaceY(defaults, 1, 0.5f, 0.37f),
            LiquidWaves.surfaceY(defaults, 1, 0.5f, 0.37f),
            0f,
        )
    }

    @Test
    fun callOrderDoesNotChangePoints() {
        val fresh = LiquidWaves.layerPoints(defaults, 2, 0.25f)
        LiquidWaves.layerPoints(defaults, 2, 1f)
        LiquidWaves.layerPoints(defaults, 0, 0.6f)
        LiquidWaves.surfaceY(defaults, 2, 0.9f, 0.1f)
        val after = LiquidWaves.layerPoints(defaults, 2, 0.25f)
        assertTrue(fresh.contentEquals(after))
    }

    @Test
    fun frameZeroIsAlreadyComposed() {
        val fill = LiquidWaves.fillFraction(LiquidWaves.DEFAULT_LEVEL, 0f)
        assertEquals(LiquidWaves.DEFAULT_LEVEL * LiquidWaves.MIN_VISIBLE_FILL, fill, 0.0001f)
        assertTrue(fill > 0f)
        val y = LiquidWaves.surfaceY(defaults, 0, 0f, 0.5f)
        assertTrue(y > 0f && y < 1f, "surface y at frame 0 was $y")
    }

    @Test
    fun levelEasesToTargetWithSpringOvershoot() {
        val level = 0.62f
        val settled = LiquidWaves.fillFraction(level, 1f)
        assertTrue(abs(settled - level) < level * 0.02f, "settled fill $settled vs level $level")
        val mid = LiquidWaves.fillFraction(level, 0.5f)
        assertTrue(mid > settled, "spring overshoot expected: mid=$mid settled=$settled")
    }

    @Test
    fun pointsPerLayerAreCappedAndSpanUnitWidth() {
        val maxed =
            LiquidParams(
                seed = 7L,
                level = 1f,
                layers = LiquidWaves.MAX_LAYERS,
                speed = LiquidWaves.MAX_SPEED,
                amplitude = LiquidWaves.MAX_AMPLITUDE,
            )
        for (layer in 0 until LiquidWaves.MAX_LAYERS) {
            val points = LiquidWaves.layerPoints(maxed, layer, 0.66f)
            assertEquals(LiquidWaves.POINTS_PER_LAYER * 2, points.size, "layer $layer")
            assertEquals(0f, points[0], 0f, "layer $layer first x")
            assertEquals(1f, points[points.size - 2], 0.0001f, "layer $layer last x")
        }
    }

    @Test
    fun surfaceStaysInUnitRangeAtMaxParams() {
        val maxed =
            LiquidParams(
                seed = 99L,
                level = 1f,
                layers = LiquidWaves.MAX_LAYERS,
                speed = LiquidWaves.MAX_SPEED,
                amplitude = LiquidWaves.MAX_AMPLITUDE,
            )
        for (phase in listOf(0f, 0.33f, 0.66f, 1f)) {
            for (layer in 0 until LiquidWaves.MAX_LAYERS) {
                var step = 0
                while (step <= 20) {
                    val x = step / 20f
                    val y = LiquidWaves.surfaceY(maxed, layer, phase, x)
                    assertTrue(y >= 0f && y <= 1f, "y=$y layer=$layer phase=$phase x=$x")
                    step++
                }
            }
        }
    }

    @Test
    fun resolverClampsTypedParamsAtBothEdges() {
        val bare = liquidCue(emptyMap())
        val defaultsResolved = CardParamResolvers.resolveLiquidWaves(bare, emptyMap())
        assertEquals(LiquidWaves.DEFAULT_SEED, defaultsResolved.seed)
        assertEquals(LiquidWaves.DEFAULT_LEVEL, defaultsResolved.level, 0f)
        assertEquals(LiquidWaves.DEFAULT_LAYERS, defaultsResolved.layers)
        assertEquals(LiquidWaves.DEFAULT_SPEED, defaultsResolved.speed, 0f)
        assertEquals(LiquidWaves.DEFAULT_AMPLITUDE, defaultsResolved.amplitude, 0f)

        val typed =
            liquidCue(
                mapOf(
                    "seed" to CardParamValue(kind = "int", intValue = 42),
                    "level" to CardParamValue(kind = "float", floatValue = 1.5f),
                    "layers" to CardParamValue(kind = "int", intValue = 99),
                    "speed" to CardParamValue(kind = "float", floatValue = 99f),
                    "amplitude" to CardParamValue(kind = "float", floatValue = 99f),
                ),
            )
        val clamped = CardParamResolvers.resolveLiquidWaves(typed, emptyMap())
        assertEquals(42L, clamped.seed)
        assertEquals(1f, clamped.level, 0f)
        assertEquals(LiquidWaves.MAX_LAYERS, clamped.layers)
        assertEquals(LiquidWaves.MAX_SPEED, clamped.speed, 0f)
        assertEquals(LiquidWaves.MAX_AMPLITUDE, clamped.amplitude, 0f)

        val underflow =
            liquidCue(
                mapOf(
                    "level" to CardParamValue(kind = "float", floatValue = -0.5f),
                    "layers" to CardParamValue(kind = "int", intValue = 0),
                    "speed" to CardParamValue(kind = "float", floatValue = 0f),
                    "amplitude" to CardParamValue(kind = "float", floatValue = -1f),
                ),
            )
        val floored = CardParamResolvers.resolveLiquidWaves(underflow, emptyMap())
        assertEquals(0f, floored.level, 0f)
        assertEquals(1, floored.layers)
        assertEquals(LiquidWaves.MIN_SPEED, floored.speed, 0f)
        assertEquals(0f, floored.amplitude, 0f)
    }

    @Test
    fun resolverClampsLegacyParamsAtBothEdges() {
        val bare = liquidCue(emptyMap())
        val legacy =
            mapOf(
                "seed" to "99",
                "level" to "2",
                "layers" to "99",
                "speed" to "99",
                "amplitude" to "99",
            )
        val clamped = CardParamResolvers.resolveLiquidWaves(bare, legacy)
        assertEquals(99L, clamped.seed)
        assertEquals(1f, clamped.level, 0f)
        assertEquals(LiquidWaves.MAX_LAYERS, clamped.layers)
        assertEquals(LiquidWaves.MAX_SPEED, clamped.speed, 0f)
        assertEquals(LiquidWaves.MAX_AMPLITUDE, clamped.amplitude, 0f)

        val flooredLegacy =
            mapOf("level" to "-1", "layers" to "0", "speed" to "0", "amplitude" to "-1")
        val floored = CardParamResolvers.resolveLiquidWaves(bare, flooredLegacy)
        assertEquals(0f, floored.level, 0f)
        assertEquals(1, floored.layers)
        assertEquals(LiquidWaves.MIN_SPEED, floored.speed, 0f)
        assertEquals(0f, floored.amplitude, 0f)

        val typedWins =
            liquidCue(mapOf("level" to CardParamValue(kind = "float", floatValue = 0.3f)))
        val resolved = CardParamResolvers.resolveLiquidWaves(typedWins, mapOf("level" to "0.9"))
        assertEquals(0.3f, resolved.level, 0f)
    }

    @Test
    fun previewParamsMatchModelDefaults() {
        val spec =
            com.rotalex.videostudio.core.engine.render.CardRegistry
                .find("bg/liquid-waves")
                ?: throw AssertionError("missing bg/liquid-waves spec")
        val seed = spec.previewParams["seed"] as DomainCardParamValue.IntValue
        val level = spec.previewParams["level"] as DomainCardParamValue.FloatValue
        val layers = spec.previewParams["layers"] as DomainCardParamValue.IntValue
        val speed = spec.previewParams["speed"] as DomainCardParamValue.FloatValue
        val amplitude = spec.previewParams["amplitude"] as DomainCardParamValue.FloatValue
        assertEquals(LiquidWaves.DEFAULT_SEED, seed.value.toLong())
        assertEquals(LiquidWaves.DEFAULT_LEVEL, level.value, 0f)
        assertEquals(LiquidWaves.DEFAULT_LAYERS, layers.value)
        assertEquals(LiquidWaves.DEFAULT_SPEED, speed.value, 0f)
        assertEquals(LiquidWaves.DEFAULT_AMPLITUDE, amplitude.value, 0f)
    }

    private fun liquidCue(params: Map<String, CardParamValue>): SceneCue =
        SceneCue(
            beatId = "beat",
            onScreen = "bg/liquid-waves",
            onText = "",
            startFrame = 0,
            endFrame = 89,
            params = params,
        )
}
