package com.rotalex.videostudio.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import com.rotalex.videostudio.core.domain.CardParamValue as DomainCardParamValue

class ParallaxMotesTest {
    private val defaults =
        ParallaxParams(
            seed = ParallaxMotes.DEFAULT_SEED,
            layers = ParallaxMotes.DEFAULT_LAYERS,
            motes = ParallaxMotes.DEFAULT_MOTES,
            drift = ParallaxMotes.DEFAULT_DRIFT,
            speed = ParallaxMotes.DEFAULT_SPEED,
        )

    @Test
    fun samePhaseTwiceGivesIdenticalPointsAndMotes() {
        val firstPoints = ParallaxMotes.layerPoints(defaults, 1, 0.5f)
        val secondPoints = ParallaxMotes.layerPoints(defaults, 1, 0.5f)
        assertTrue(firstPoints.contentEquals(secondPoints))
        val firstMote = ParallaxMotes.moteAt(defaults, 3, 0.5f)
        val secondMote = ParallaxMotes.moteAt(defaults, 3, 0.5f)
        assertEquals(firstMote.x, secondMote.x, 0f)
        assertEquals(firstMote.y, secondMote.y, 0f)
        assertEquals(firstMote.alpha, secondMote.alpha, 0f)
        assertEquals(firstMote.radiusDp, secondMote.radiusDp, 0f)
    }

    @Test
    fun callOrderDoesNotChangePointsOrMotes() {
        val freshPoints = ParallaxMotes.layerPoints(defaults, 2, 0.25f)
        val freshMotes = ParallaxMotes.motes(defaults, 0.25f)
        ParallaxMotes.layerPoints(defaults, 2, 1f)
        ParallaxMotes.motes(defaults, 0.9f)
        ParallaxMotes.moteAt(defaults, 0, 0.6f)
        val afterPoints = ParallaxMotes.layerPoints(defaults, 2, 0.25f)
        val afterMotes = ParallaxMotes.motes(defaults, 0.25f)
        assertTrue(freshPoints.contentEquals(afterPoints))
        assertEquals(freshMotes.size, afterMotes.size)
        for (index in freshMotes.indices) {
            assertEquals(freshMotes[index].x, afterMotes[index].x, 0f, "mote $index x")
            assertEquals(freshMotes[index].y, afterMotes[index].y, 0f, "mote $index y")
            assertEquals(freshMotes[index].alpha, afterMotes[index].alpha, 0f, "mote $index alpha")
        }
    }

    @Test
    fun frameZeroIsAlreadyComposed() {
        val motes = ParallaxMotes.motes(defaults, 0f)
        assertEquals(ParallaxMotes.DEFAULT_MOTES, motes.size)
        assertTrue(motes.any { it.alpha > 0.05f }, "no visible mote at frame 0")
        val y = ParallaxMotes.layerSurfaceY(defaults, 0, 0f, 0.5f)
        assertTrue(y > 0f && y < 1f, "layer surface y at frame 0 was $y")
    }

    @Test
    fun motesWrapDeterministicallyWithinUnitSquare() {
        val fast = defaults.copy(speed = ParallaxMotes.MAX_SPEED)
        for (phase in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            for (mote in ParallaxMotes.motes(fast, phase)) {
                assertTrue(mote.x >= 0f && mote.x <= 1f, "x=${mote.x} phase=$phase")
                assertTrue(mote.y >= 0f && mote.y <= 1f, "y=${mote.y} phase=$phase")
                assertTrue(mote.alpha >= 0f && mote.alpha <= 1f, "alpha=${mote.alpha}")
            }
        }
        val start = ParallaxMotes.moteAt(fast, 0, 0f)
        val end = ParallaxMotes.moteAt(fast, 0, 1f)
        assertNotEquals(start.y, end.y)
    }

    @Test
    fun pointsPerLayerAreCappedAndSpanUnitWidth() {
        val maxed =
            ParallaxParams(
                seed = 7L,
                layers = ParallaxMotes.MAX_LAYERS,
                motes = ParallaxMotes.MAX_MOTES,
                drift = ParallaxMotes.MAX_DRIFT,
                speed = ParallaxMotes.MAX_SPEED,
            )
        for (layer in 0 until ParallaxMotes.MAX_LAYERS) {
            val points = ParallaxMotes.layerPoints(maxed, layer, 0.66f)
            assertEquals(ParallaxMotes.POINTS_PER_LAYER * 2, points.size, "layer $layer")
            assertEquals(0f, points[0], 0f, "layer $layer first x")
            assertEquals(1f, points[points.size - 2], 0.0001f, "layer $layer last x")
        }
        assertEquals(ParallaxMotes.MAX_MOTES, ParallaxMotes.motes(maxed, 0.5f).size)
    }

    @Test
    fun resolverClampsTypedParamsAtBothEdges() {
        val bare = parallaxCue(emptyMap())
        val resolvedDefaults = CardParamResolvers.resolveParallaxMotes(bare, emptyMap())
        assertEquals(ParallaxMotes.DEFAULT_SEED, resolvedDefaults.seed)
        assertEquals(ParallaxMotes.DEFAULT_LAYERS, resolvedDefaults.layers)
        assertEquals(ParallaxMotes.DEFAULT_MOTES, resolvedDefaults.motes)
        assertEquals(ParallaxMotes.DEFAULT_DRIFT, resolvedDefaults.drift, 0f)
        assertEquals(ParallaxMotes.DEFAULT_SPEED, resolvedDefaults.speed, 0f)

        val typed =
            parallaxCue(
                mapOf(
                    "seed" to CardParamValue(kind = "int", intValue = 42),
                    "layers" to CardParamValue(kind = "int", intValue = 99),
                    "motes" to CardParamValue(kind = "int", intValue = 500),
                    "drift" to CardParamValue(kind = "float", floatValue = 99f),
                    "speed" to CardParamValue(kind = "float", floatValue = 99f),
                ),
            )
        val clamped = CardParamResolvers.resolveParallaxMotes(typed, emptyMap())
        assertEquals(42L, clamped.seed)
        assertEquals(ParallaxMotes.MAX_LAYERS, clamped.layers)
        assertEquals(ParallaxMotes.MAX_MOTES, clamped.motes)
        assertEquals(ParallaxMotes.MAX_DRIFT, clamped.drift, 0f)
        assertEquals(ParallaxMotes.MAX_SPEED, clamped.speed, 0f)

        val underflow =
            parallaxCue(
                mapOf(
                    "layers" to CardParamValue(kind = "int", intValue = 0),
                    "motes" to CardParamValue(kind = "int", intValue = -5),
                    "drift" to CardParamValue(kind = "float", floatValue = -1f),
                    "speed" to CardParamValue(kind = "float", floatValue = 0f),
                ),
            )
        val floored = CardParamResolvers.resolveParallaxMotes(underflow, emptyMap())
        assertEquals(1, floored.layers)
        assertEquals(0, floored.motes)
        assertEquals(0f, floored.drift, 0f)
        assertEquals(ParallaxMotes.MIN_SPEED, floored.speed, 0f)
    }

    @Test
    fun resolverClampsLegacyParamsAtBothEdges() {
        val bare = parallaxCue(emptyMap())
        val legacy =
            mapOf(
                "seed" to "99",
                "layers" to "99",
                "motes" to "500",
                "drift" to "99",
                "speed" to "99",
            )
        val clamped = CardParamResolvers.resolveParallaxMotes(bare, legacy)
        assertEquals(99L, clamped.seed)
        assertEquals(ParallaxMotes.MAX_LAYERS, clamped.layers)
        assertEquals(100, clamped.motes)
        assertEquals(ParallaxMotes.MAX_MOTES, clamped.motes)
        assertEquals(ParallaxMotes.MAX_DRIFT, clamped.drift, 0f)
        assertEquals(ParallaxMotes.MAX_SPEED, clamped.speed, 0f)

        val flooredLegacy = mapOf("layers" to "0", "motes" to "-5", "drift" to "-1", "speed" to "0")
        val floored = CardParamResolvers.resolveParallaxMotes(bare, flooredLegacy)
        assertEquals(1, floored.layers)
        assertEquals(0, floored.motes)
        assertEquals(0f, floored.drift, 0f)
        assertEquals(ParallaxMotes.MIN_SPEED, floored.speed, 0f)

        val typedWins =
            parallaxCue(mapOf("motes" to CardParamValue(kind = "int", intValue = 12)))
        val resolved = CardParamResolvers.resolveParallaxMotes(typedWins, mapOf("motes" to "90"))
        assertEquals(12, resolved.motes)
    }

    @Test
    fun previewParamsMatchModelDefaults() {
        val spec =
            com.rotalex.videostudio.core.engine.render.CardRegistry
                .find("bg/parallax-motes")
                ?: throw AssertionError("missing bg/parallax-motes spec")
        val seed = spec.previewParams["seed"] as DomainCardParamValue.IntValue
        val layers = spec.previewParams["layers"] as DomainCardParamValue.IntValue
        val motes = spec.previewParams["motes"] as DomainCardParamValue.IntValue
        val drift = spec.previewParams["drift"] as DomainCardParamValue.FloatValue
        val speed = spec.previewParams["speed"] as DomainCardParamValue.FloatValue
        assertEquals(ParallaxMotes.DEFAULT_SEED, seed.value.toLong())
        assertEquals(ParallaxMotes.DEFAULT_LAYERS, layers.value)
        assertEquals(ParallaxMotes.DEFAULT_MOTES, motes.value)
        assertEquals(ParallaxMotes.DEFAULT_DRIFT, drift.value, 0f)
        assertEquals(ParallaxMotes.DEFAULT_SPEED, speed.value, 0f)
    }

    private fun parallaxCue(params: Map<String, CardParamValue>): SceneCue =
        SceneCue(
            beatId = "beat",
            onScreen = "bg/parallax-motes",
            onText = "",
            startFrame = 0,
            endFrame = 89,
            params = params,
        )
}
