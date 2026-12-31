package com.rotalex.videostudio.render

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.rotalex.videostudio.core.domain.CardParamValue as DomainCardParamValue

class MetaballsTest {
    private val defaults =
        MetaballsParams(
            seed = Metaballs.DEFAULT_SEED,
            balls = Metaballs.DEFAULT_BALLS,
            radius = Metaballs.DEFAULT_RADIUS,
            speed = Metaballs.DEFAULT_SPEED,
            threshold = Metaballs.DEFAULT_THRESHOLD,
        )

    @Test
    fun samePhaseTwiceGivesIdenticalFieldAndContours() {
        val first = Metaballs.contourData(defaults, 0.5f)
        val second = Metaballs.contourData(defaults, 0.5f)
        assertEquals(first.pointCount, second.pointCount)
        assertTrue(first.points.contentEquals(second.points))
        assertTrue(first.offsets.contentEquals(second.offsets))
        assertTrue(first.counts.contentEquals(second.counts))
        assertEquals(
            Metaballs.field(defaults, 0.5f, 0.37f, 0.62f),
            Metaballs.field(defaults, 0.5f, 0.37f, 0.62f),
            0f,
        )
    }

    @Test
    fun callOrderDoesNotChangeFieldOrContours() {
        val fresh = Metaballs.contourData(defaults, 0.25f)
        Metaballs.contourData(defaults, 1f)
        Metaballs.contourData(defaults.copy(balls = Metaballs.MAX_BALLS), 0.6f)
        Metaballs.field(defaults, 0.9f, 0.1f, 0.1f)
        val after = Metaballs.contourData(defaults, 0.25f)
        assertEquals(fresh.pointCount, after.pointCount)
        assertTrue(fresh.points.contentEquals(after.points))
        assertTrue(fresh.offsets.contentEquals(after.offsets))
        assertTrue(fresh.counts.contentEquals(after.counts))
    }

    @Test
    fun seamIsContinuousNoPoppingAtPhaseWrap() {
        val end = Metaballs.field(defaults, 1f, 0.37f, 0.62f)
        val start = Metaballs.field(defaults, 0f, 0.37f, 0.62f)
        assertEquals(start.toDouble(), end.toDouble(), 0.001)
        val nearEnd = Metaballs.field(defaults, 0.999f, 0.37f, 0.62f)
        assertTrue(abs(nearEnd - start) < 0.1, "field jump at seam: $nearEnd vs $start")
        val endContours = Metaballs.contourData(defaults, 1f)
        val startContours = Metaballs.contourData(defaults, 0f)
        assertEquals(startContours.pointCount, endContours.pointCount)
        assertTrue(startContours.points.contentEquals(endContours.points))
        assertTrue(startContours.offsets.contentEquals(endContours.offsets))
        assertTrue(startContours.counts.contentEquals(endContours.counts))
    }

    @Test
    fun frameZeroIsFusedSomewhere() {
        val contours = Metaballs.contourData(defaults, 0f)
        assertTrue(contours.pointCount > 0, "no contour at frame 0")
        var inside = 0
        var row = 0
        while (row < 9) {
            var col = 0
            while (col < 9) {
                val x = col / 8f
                val y = row / 8f
                if (Metaballs.field(defaults, 0f, x, y) >= Metaballs.DEFAULT_THRESHOLD) inside++
                col++
            }
            row++
        }
        assertTrue(inside >= 3, "frame 0 mostly empty: $inside/81 samples inside")
    }

    @Test
    fun blobCentersStayInMarginAndFieldIsFinite() {
        val maxed =
            MetaballsParams(
                seed = 7L,
                balls = Metaballs.MAX_BALLS,
                radius = Metaballs.MAX_RADIUS,
                speed = Metaballs.MAX_SPEED,
                threshold = Metaballs.DEFAULT_THRESHOLD,
            )
        for (phase in listOf(0f, 0.33f, 0.66f, 1f)) {
            var index = 0
            while (index < Metaballs.MAX_BALLS) {
                val (x, y) = Metaballs.ballCenter(maxed, index, phase)
                assertTrue(x >= 0f && x <= 1f, "ball $index x=$x phase=$phase")
                assertTrue(y >= 0f && y <= 1f, "ball $index y=$y phase=$phase")
                index++
            }
            val value = Metaballs.field(maxed, phase, 0.5f, 0.5f)
            assertTrue(value.isFinite(), "non-finite field $value")
        }
    }

    @Test
    fun costBoundAtMaxParams() {
        assertEquals(
            Metaballs.GRID_CELLS * Metaballs.GRID_CELLS * Metaballs.MAX_BALLS,
            Metaballs.MAX_FIELD_EVALUATIONS,
        )
        assertTrue(Metaballs.MAX_FIELD_EVALUATIONS <= 40000, "field eval cap too high")
        assertTrue(Metaballs.GRID_CELLS >= 16, "grid too coarse for smooth contours")
        val maxed =
            MetaballsParams(
                seed = 7L,
                balls = Metaballs.MAX_BALLS,
                radius = Metaballs.MAX_RADIUS,
                speed = Metaballs.MAX_SPEED,
                threshold = Metaballs.MIN_THRESHOLD,
            )
        val contours = Metaballs.contourData(maxed, 0.5f)
        var totalPoints = 0
        var contourIndex = 0
        while (contourIndex < contours.counts.size) {
            totalPoints += contours.counts[contourIndex] / 2
            assertTrue(contours.counts[contourIndex] % 2 == 0, "odd contour size")
            contourIndex++
        }
        assertTrue(totalPoints <= Metaballs.MAX_CONTOUR_POINTS, "contours $totalPoints over cap")
    }

    @Test
    fun resolverClampsTypedParamsAtBothEdges() {
        val bare = metaballsCue(emptyMap())
        val resolvedDefaults = CardParamResolvers.resolveMetaballs(bare, emptyMap())
        assertEquals(Metaballs.DEFAULT_SEED, resolvedDefaults.seed)
        assertEquals(Metaballs.DEFAULT_BALLS, resolvedDefaults.balls)
        assertEquals(Metaballs.DEFAULT_RADIUS, resolvedDefaults.radius, 0f)
        assertEquals(Metaballs.DEFAULT_SPEED, resolvedDefaults.speed, 0f)
        assertEquals(Metaballs.DEFAULT_THRESHOLD, resolvedDefaults.threshold, 0f)

        val typed =
            metaballsCue(
                mapOf(
                    "seed" to CardParamValue(kind = "int", intValue = -9),
                    "balls" to CardParamValue(kind = "int", intValue = 99),
                    "radius" to CardParamValue(kind = "float", floatValue = 99f),
                    "speed" to CardParamValue(kind = "float", floatValue = 99f),
                    "threshold" to CardParamValue(kind = "float", floatValue = 99f),
                ),
            )
        val clamped = CardParamResolvers.resolveMetaballs(typed, emptyMap())
        assertEquals(0L, clamped.seed)
        assertEquals(Metaballs.MAX_BALLS, clamped.balls)
        assertEquals(Metaballs.MAX_RADIUS, clamped.radius, 0f)
        assertEquals(Metaballs.MAX_SPEED, clamped.speed, 0f)
        assertEquals(Metaballs.MAX_THRESHOLD, clamped.threshold, 0f)

        val underflow =
            metaballsCue(
                mapOf(
                    "balls" to CardParamValue(kind = "int", intValue = -2),
                    "radius" to CardParamValue(kind = "float", floatValue = -1f),
                    "speed" to CardParamValue(kind = "float", floatValue = 0f),
                    "threshold" to CardParamValue(kind = "float", floatValue = -1f),
                ),
            )
        val floored = CardParamResolvers.resolveMetaballs(underflow, emptyMap())
        assertEquals(0, floored.balls)
        assertEquals(0f, floored.radius, 0f)
        assertEquals(Metaballs.MIN_SPEED, floored.speed, 0f)
        assertEquals(Metaballs.MIN_THRESHOLD, floored.threshold, 0f)
    }

    @Test
    fun resolverLegacyNaNInfiniteAndSeedHygiene() {
        val bare = metaballsCue(emptyMap())
        val legacy =
            mapOf(
                "seed" to "-123456789",
                "speed" to "NaN",
                "threshold" to "Infinity",
                "balls" to "99",
                "radius" to "-1",
            )
        val resolved = CardParamResolvers.resolveMetaballs(bare, legacy)
        assertEquals(0L, resolved.seed)
        assertEquals(Metaballs.DEFAULT_SPEED, resolved.speed, 0f)
        assertEquals(Metaballs.DEFAULT_THRESHOLD, resolved.threshold, 0f)
        assertEquals(Metaballs.MAX_BALLS, resolved.balls)
        assertEquals(0f, resolved.radius, 0f)
    }

    @Test
    fun previewParamsMatchModelDefaults() {
        val spec =
            com.rotalex.videostudio.core.engine.render.CardRegistry
                .find("bg/metaballs")
                ?: throw AssertionError("missing bg/metaballs spec")
        val seed = spec.previewParams["seed"] as DomainCardParamValue.IntValue
        val balls = spec.previewParams["balls"] as DomainCardParamValue.IntValue
        val radius = spec.previewParams["radius"] as DomainCardParamValue.FloatValue
        val speed = spec.previewParams["speed"] as DomainCardParamValue.FloatValue
        val threshold = spec.previewParams["threshold"] as DomainCardParamValue.FloatValue
        assertEquals(Metaballs.DEFAULT_SEED, seed.value.toLong())
        assertEquals(Metaballs.DEFAULT_BALLS, balls.value)
        assertEquals(Metaballs.DEFAULT_RADIUS, radius.value, 0f)
        assertEquals(Metaballs.DEFAULT_SPEED, speed.value, 0f)
        assertEquals(Metaballs.DEFAULT_THRESHOLD, threshold.value, 0f)
    }

    private fun metaballsCue(params: Map<String, CardParamValue>): SceneCue =
        SceneCue(
            beatId = "beat",
            onScreen = "bg/metaballs",
            onText = "",
            startFrame = 0,
            endFrame = 89,
            params = params,
        )
}
