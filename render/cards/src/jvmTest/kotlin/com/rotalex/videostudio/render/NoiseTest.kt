package com.rotalex.videostudio.render

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Pins the pure noise core against an independent double-precision
 * reference of the published simplex algorithm and the repo's
 * mulberry32 hash. Declared tolerance: 1e-5 (vectors printed to six
 * decimals; implementation stores Float outputs).
 */
class NoiseTest {
    private val tolerance: Float = 0.00001f
    private val seeds = listOf(7L, 42L, 20261221L)
    private val points2 =
        listOf(
            0.31f to 0.47f,
            1.23f to -2.71f,
            -3.17f to 4.09f,
            7.73f to -0.37f,
        )
    private val points3 =
        listOf(
            Triple(0.31f, 0.47f, 0.83f),
            Triple(1.23f, -2.71f, 0.67f),
            Triple(-3.17f, 4.09f, -1.53f),
            Triple(7.73f, -0.37f, 2.19f),
        )

    @Test
    fun noise2MatchesReferenceVectors() {
        val vectors =
            listOf(
                listOf(0.193973f, -0.547832f, 0.167146f, 0.23571f),
                listOf(0.273511f, -0.349818f, 0.668594f, -0.337249f),
                listOf(0.258374f, -0.545454f, -0.628871f, 0.337249f),
            )
        for (seedIndex in seeds.indices) {
            for (pointIndex in points2.indices) {
                val (x, y) = points2[pointIndex]
                assertEquals(
                    vectors[seedIndex][pointIndex],
                    Noise.noise2(seeds[seedIndex], x, y),
                    tolerance,
                    "noise2 seed=${seeds[seedIndex]} point=$pointIndex",
                )
            }
        }
    }

    @Test
    fun noise3MatchesReferenceVectors() {
        val vectors =
            listOf(
                listOf(0.344077f, 0.697509f, 0.086762f, 0.509971f),
                listOf(0.325138f, 0.353308f, -0.21733f, 0.292825f),
                listOf(-0.347087f, 0.464149f, -0.353736f, -0.306539f),
            )
        for (seedIndex in seeds.indices) {
            for (pointIndex in points3.indices) {
                val (x, y, z) = points3[pointIndex]
                assertEquals(
                    vectors[seedIndex][pointIndex],
                    Noise.noise3(seeds[seedIndex], x, y, z),
                    tolerance,
                    "noise3 seed=${seeds[seedIndex]} point=$pointIndex",
                )
            }
        }
    }

    @Test
    fun fbm2MatchesReferenceVectors() {
        val vectors =
            listOf(
                listOf(-0.099491f, -0.141872f, 0.045642f, 0.294898f),
                listOf(0.02674f, 0.025997f, 0.550496f, -0.185633f),
                listOf(0.071207f, -0.290013f, -0.359496f, 0.068141f),
            )
        for (seedIndex in seeds.indices) {
            for (pointIndex in points2.indices) {
                val (x, y) = points2[pointIndex]
                assertEquals(
                    vectors[seedIndex][pointIndex],
                    Noise.fbm2(seeds[seedIndex], x, y, 4, 2f, 0.5f),
                    tolerance,
                    "fbm2 seed=${seeds[seedIndex]} point=$pointIndex",
                )
            }
        }
    }

    @Test
    fun fbm3MatchesReferenceVectors() {
        val vectors =
            listOf(
                listOf(0.288679f, 0.315853f, 0.135783f, 0.305799f),
                listOf(0.074634f, 0.099824f, -0.070189f, 0.048502f),
                listOf(-0.263078f, 0.207499f, -0.18328f, -0.347357f),
            )
        for (seedIndex in seeds.indices) {
            for (pointIndex in points3.indices) {
                val (x, y, z) = points3[pointIndex]
                assertEquals(
                    vectors[seedIndex][pointIndex],
                    Noise.fbm3(seeds[seedIndex], x, y, z, 3, 2f, 0.5f),
                    tolerance,
                    "fbm3 seed=${seeds[seedIndex]} point=$pointIndex",
                )
            }
        }
    }

    @Test
    fun noiseAndFbmStayInUnitRangeWithNearZeroMean() {
        assertSweep("noise2") { x, y -> Noise.noise2(7L, x, y) }
        assertSweep("noise3") { x, y -> Noise.noise3(7L, x, y, 0.37f) }
        assertSweep("fbm2") { x, y -> Noise.fbm2(7L, x, y, 4, 2f, 0.5f) }
        assertSweep("fbm3") { x, y -> Noise.fbm3(7L, x, y, 0.37f, 3, 2f, 0.5f) }
    }

    private fun assertSweep(
        name: String,
        sample: (Float, Float) -> Float,
    ) {
        var low = Float.MAX_VALUE
        var high = -Float.MAX_VALUE
        var total = 0.0
        var count = 0
        for (a in 0 until 60) {
            for (b in 0 until 60) {
                val x = -8f + a * STEP
                val y = -8f + b * STEP
                val value = sample(x, y)
                assertTrue(value >= -1f && value <= 1f, "$name out of range: $value at ($x,$y)")
                low = minOf(low, value)
                high = maxOf(high, value)
                total += value.toDouble()
                count++
            }
        }
        val mean = total / count.toDouble()
        assertTrue(abs(mean) < 0.05, "$name mean $mean is not near zero")
        assertTrue(low < -0.4f, "$name never dips low: min=$low")
        assertTrue(high > 0.4f, "$name never rises high: max=$high")
    }

    @Test
    fun noiseIsContinuousAcrossCellBorders() {
        var previous2 = Noise.noise2(7L, -5f, 0.37f)
        var previous3 = Noise.noise3(7L, -5f, 0.37f, 0.11f)
        var maxDelta2 = 0f
        var maxDelta3 = 0f
        for (index in 1..2000) {
            val x = -5f + index * 0.005f
            val current2 = Noise.noise2(7L, x, 0.37f)
            val current3 = Noise.noise3(7L, x, 0.37f, 0.11f)
            maxDelta2 = maxOf(maxDelta2, abs(current2 - previous2))
            maxDelta3 = maxOf(maxDelta3, abs(current3 - previous3))
            previous2 = current2
            previous3 = current3
        }
        assertTrue(maxDelta2 < 0.1f, "noise2 jumps by $maxDelta2 on a 0.005 step")
        assertTrue(maxDelta3 < 0.1f, "noise3 jumps by $maxDelta3 on a 0.005 step")
        val skew = 0.5f * (sqrt(3f) - 1f)
        for (cell in -3..3) {
            val boundary = (cell - 0.37f * skew) / (1f + skew)
            val below = Noise.noise2(7L, boundary - 0.0005f, 0.37f)
            val above = Noise.noise2(7L, boundary + 0.0005f, 0.37f)
            assertTrue(abs(above - below) < 0.02f, "noise2 border $cell delta ${abs(above - below)}")
        }
    }

    @Test
    fun seedsChangeTheFieldAndRepeatedCallsAreBitIdentical() {
        val x = 0.31f
        val y = 0.47f
        val z = 0.83f
        assertNotEquals(Noise.noise2(7L, x, y), Noise.noise2(42L, x, y))
        assertNotEquals(Noise.noise3(7L, x, y, z), Noise.noise3(42L, x, y, z))
        assertNotEquals(Noise.fbm2(7L, x, y, 4, 2f, 0.5f), Noise.fbm2(42L, x, y, 4, 2f, 0.5f))
        assertNotEquals(Noise.fbm3(7L, x, y, z, 3, 2f, 0.5f), Noise.fbm3(42L, x, y, z, 3, 2f, 0.5f))
        assertEquals(Noise.noise2(7L, x, y), Noise.noise2(7L, x, y), 0f)
        assertEquals(Noise.noise3(7L, x, y, z), Noise.noise3(7L, x, y, z), 0f)
        assertEquals(Noise.fbm2(7L, x, y, 4, 2f, 0.5f), Noise.fbm2(7L, x, y, 4, 2f, 0.5f), 0f)
        assertEquals(Noise.fbm3(7L, x, y, z, 3, 2f, 0.5f), Noise.fbm3(7L, x, y, z, 3, 2f, 0.5f), 0f)
    }

    @Test
    fun fbmNormalizesAndHonorsOctavesLacunarityAndGain() {
        val x = 0.31f
        val y = 0.47f
        val z = 0.83f
        assertEquals(Noise.noise2(7L, x, y), Noise.fbm2(7L, x, y, 1, 2f, 0.5f), 0f)
        assertEquals(Noise.noise3(7L, x, y, z), Noise.fbm3(7L, x, y, z, 1, 2f, 0.5f), 0f)
        assertEquals(Noise.fbm2(7L, x, y, 1, 2f, 0.5f), Noise.fbm2(7L, x, y, 0, 2f, 0.5f), 0f)
        assertEquals(Noise.fbm2(7L, x, y, 8, 2f, 0.5f), Noise.fbm2(7L, x, y, 12, 2f, 0.5f), 0f)
        assertEquals(Noise.fbm3(7L, x, y, z, 1, 2f, 0.5f), Noise.fbm3(7L, x, y, z, 0, 2f, 0.5f), 0f)
        assertEquals(Noise.fbm3(7L, x, y, z, 8, 2f, 0.5f), Noise.fbm3(7L, x, y, z, 12, 2f, 0.5f), 0f)
        assertEquals(Noise.noise2(7L, x, y), Noise.fbm2(7L, x, y, 4, 2f, 0f), 0f)
        assertEquals(Noise.noise3(7L, x, y, z), Noise.fbm3(7L, x, y, z, 4, 2f, 0f), 0f)
        assertEquals(Noise.fbm2(7L, x, y, 4, 2f, 1f), Noise.fbm2(7L, x, y, 4, 2f, 2f), 0f)
        assertEquals(Noise.fbm2(7L, x, y, 4, 2f, 0f), Noise.fbm2(7L, x, y, 4, 2f, -1f), 0f)
        val twoOctaves = (Noise.noise2(7L, x, y) + Noise.noise2(7L, x * 2f, y * 2f)) * 0.5f
        assertEquals(twoOctaves, Noise.fbm2(7L, x, y, 2, 2f, 1f), tolerance)
        assertNotEquals(Noise.fbm2(7L, x, y, 4, 2f, 0.5f), Noise.fbm2(7L, x, y, 4, 3f, 0.5f))
        assertNotEquals(Noise.fbm3(7L, x, y, z, 3, 2f, 0.5f), Noise.fbm3(7L, x, y, z, 3, 3f, 0.5f))
        assertEquals(Noise.fbm2(7L, x, y, 4, 1f, 0.5f), Noise.fbm2(7L, x, y, 4, 0.25f, 0.5f), 0f)
        assertEquals(Noise.fbm2(7L, x, y, 4, 8f, 0.5f), Noise.fbm2(7L, x, y, 4, 20f, 0.5f), 0f)
    }

    private companion object {
        const val STEP: Float = 16f / 59f
    }
}
