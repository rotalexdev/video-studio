package com.rotalex.videostudio.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SeededRandomTest {

    private val tolerance: Float = 0.0001f

    @Test
    fun seedFortyTwoMatchesSpecVector() {
        val expected = listOf(0.60110375f, 0.44829056f, 0.85246579f, 0.66973404f, 0.17481390f)
        val random = SeededRandom(42L)
        for (value in expected) {
            assertEquals(value, random.nextFloat(), tolerance)
        }
    }

    @Test
    fun seedZeroMatchesSpecVector() {
        val expected = listOf(0.26642921f, 0.00032975f, 0.22327203f, 0.14620215f, 0.46732782f)
        val random = SeededRandom(0L)
        for (value in expected) {
            assertEquals(value, random.nextFloat(), tolerance)
        }
    }

    @Test
    fun sameSeedSameSequence() {
        val first = SeededRandom(7L)
        val second = SeededRandom(7L)
        for (index in 0 until 100) {
            assertEquals(first.nextFloat(), second.nextFloat(), 0f, "draw $index")
        }
    }

    @Test
    fun valuesStayInRange() {
        val random = SeededRandom(123L)
        for (index in 0 until 1000) {
            val value = random.nextFloat()
            assertTrue(value >= 0f && value < 1f, "out of range at $index: $value")
        }
        val ranged = SeededRandom(9L)
        for (index in 0 until 100) {
            val value = ranged.nextFloat(10f, 20f)
            assertTrue(value >= 10f && value < 20f, "ranged out of range at $index: $value")
        }
    }

    @Test
    fun nextIntRejectsNonPositiveBound() {
        var threw = false
        try {
            SeededRandom(1L).nextInt(0)
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("positive"))
            threw = true
        }
        assertTrue(threw, "nextInt(0) throws")
    }

    @Test
    fun nextIntHitsEveryFace() {
        val random = SeededRandom(42L)
        val seen = BooleanArray(6)
        for (index in 0 until 6000) {
            seen[random.nextInt(6)] = true
        }
        assertTrue(seen.all { it }, "all faces 0..5 appear")
    }

    @Test
    fun nextBooleanProducesBothValues() {
        val random = SeededRandom(3L)
        var sawTrue = false
        var sawFalse = false
        for (index in 0 until 100) {
            if (random.nextBoolean()) {
                sawTrue = true
            } else {
                sawFalse = true
            }
        }
        assertTrue(sawTrue && sawFalse, "both boolean values appear")
    }

    @Test
    fun hash01IsOrderIndependent() {
        val forward = listOf(5, 3, 9).map { SeededRandom.hash01(11L, it) }
        val shuffled = listOf(3, 9, 5).map { SeededRandom.hash01(11L, it) }
        assertEquals(forward[0], shuffled[2], 0f)
        assertEquals(forward[1], shuffled[0], 0f)
        assertEquals(forward[2], shuffled[1], 0f)
        for (index in 0 until 50) {
            val value = SeededRandom.hash01(99L, index)
            assertTrue(value >= 0f && value < 1f, "hash01 out of range at $index")
        }
    }
}
