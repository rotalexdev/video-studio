package com.rotalex.videostudio.render

import kotlin.math.cos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MotionTest {
    private val tolerance: Float = 0.0001f

    @Test
    fun springSecondsFamilyMatchesSpecVectors() {
        assertSpring(14f, 0.85f, listOf(0.444742f, 0.934441f, 1.004410f, 0.999987f))
        assertSpring(22f, 0.90f, listOf(0.687334f, 0.995304f, 1.000099f, 1.000000f))
        assertSpring(8f, 0.95f, listOf(0.195107f, 0.612596f, 0.928357f, 0.999487f))
        assertSpring(10f, 0.70f, listOf(0.305946f, 0.870573f, 1.039775f, 0.998727f))
        assertSpring(6f, 1.00f, listOf(0.121901f, 0.442175f, 0.800852f, 0.982649f))
        assertSpring(16f, 0.45f, listOf(0.688328f, 1.184978f, 0.971751f, 0.999741f))
    }

    private fun assertSpring(
        omega: Float,
        zeta: Float,
        expected: List<Float>,
    ) {
        val times = listOf(0.10f, 0.25f, 0.50f, 1.00f)
        for (index in times.indices) {
            assertEquals(
                expected[index],
                Motion.springAt(times[index], omega, zeta),
                tolerance,
                "spring omega=$omega zeta=$zeta t=${times[index]}",
            )
        }
    }

    @Test
    fun springPhasePresetsMatchSpecVectors() {
        val phases = listOf(0.25f, 0.50f, 0.75f, 1.00f)
        val morph = listOf(0.723606f, 0.991113f, 1.005043f, 1.000754f)
        val soft = listOf(0.657186f, 1.050349f, 1.042943f, 1.001394f)
        val snap = listOf(1.079355f, 1.012364f, 0.993253f, 1.001629f)
        for (index in phases.indices) {
            assertEquals(morph[index], Motion.springMorph(phases[index]), tolerance)
            assertEquals(soft[index], Motion.springSoft(phases[index]), tolerance)
            assertEquals(snap[index], Motion.springSnap(phases[index]), tolerance)
        }
    }

    @Test
    fun easingVectorsMatchSpec() {
        val xs = listOf(0.25f, 0.50f, 0.75f)
        val bounce = listOf(0.472656f, 0.765625f, 0.972656f)
        val elastic = listOf(0.911612f, 1.015625f, 1.005524f)
        val back = listOf(0.817410f, 1.087697f, 1.064137f)
        val overshoot = listOf(0.955281f, 1.051624f, 1.018134f)
        val softOut = listOf(0.825622f, 0.971779f, 0.997677f)
        val settle = listOf(0.706463f, 0.991423f, 1.025552f)
        for (index in xs.indices) {
            val x = xs[index]
            assertEquals(bounce[index], Motion.easeOutBounce(x), tolerance, "bounce $x")
            assertEquals(elastic[index], Motion.easeOutElastic(x), tolerance, "elastic $x")
            assertEquals(back[index], Motion.easeOutBack(x), tolerance, "back $x")
            assertEquals(overshoot[index], Motion.easeOvershoot(x), tolerance, "overshoot $x")
            assertEquals(softOut[index], Motion.easeSoftOut(x), tolerance, "softOut $x")
            assertEquals(settle[index], Motion.easeSettle(x), tolerance, "settle $x")
        }
        assertEquals(0.988125f, Motion.easeOutBounce(0.9f), tolerance)
    }

    @Test
    fun everyEasingHitsEndpointsAndClampsInput() {
        for ((name, easing) in easings()) {
            assertEquals(0f, easing(0f), tolerance, "$name at 0")
            assertEquals(1f, easing(1f), tolerance, "$name at 1")
            assertEquals(0f, easing(-0.5f), tolerance, "$name below range")
            assertEquals(1f, easing(1.5f), tolerance, "$name above range")
        }
    }

    private fun easings(): List<Pair<String, (Float) -> Float>> =
        listOf(
            "linear" to Motion::easeLinear,
            "inQuad" to Motion::easeInQuad,
            "outQuad" to Motion::easeOutQuad,
            "inOutQuad" to Motion::easeInOutQuad,
            "inCubic" to Motion::easeInCubic,
            "outCubic" to Motion::easeOutCubic,
            "inOutCubic" to Motion::easeInOutCubic,
            "inQuart" to Motion::easeInQuart,
            "outQuart" to Motion::easeOutQuart,
            "inOutQuart" to Motion::easeInOutQuart,
            "inQuint" to Motion::easeInQuint,
            "outQuint" to Motion::easeOutQuint,
            "inOutQuint" to Motion::easeInOutQuint,
            "inSine" to Motion::easeInSine,
            "outSine" to Motion::easeOutSine,
            "inOutSine" to Motion::easeInOutSine,
            "inExpo" to Motion::easeInExpo,
            "outExpo" to Motion::easeOutExpo,
            "inOutExpo" to Motion::easeInOutExpo,
            "inCirc" to Motion::easeInCirc,
            "outCirc" to Motion::easeOutCirc,
            "inOutCirc" to Motion::easeInOutCirc,
            "inBack" to Motion::easeInBack,
            "outBack" to Motion::easeOutBack,
            "inOutBack" to Motion::easeInOutBack,
            "inBounce" to Motion::easeInBounce,
            "outBounce" to Motion::easeOutBounce,
            "inOutBounce" to Motion::easeInOutBounce,
            "inElastic" to Motion::easeInElastic,
            "outElastic" to Motion::easeOutElastic,
            "inOutElastic" to Motion::easeInOutElastic,
            "overshoot" to Motion::easeOvershoot,
            "softOut" to Motion::easeSoftOut,
            "settle" to Motion::easeSettle,
        )

    @Test
    fun cubicAndBackAgreeWithAnimOnSweep() {
        for (step in 0..100) {
            val x = step.toFloat() / 100f
            assertEquals(Anim.easeInCubic(x), Motion.easeInCubic(x), 0f, "inCubic $x")
            assertEquals(Anim.easeOutCubic(x), Motion.easeOutCubic(x), 0f, "outCubic $x")
            assertEquals(Anim.easeInOutCubic(x), Motion.easeInOutCubic(x), 0f, "inOutCubic $x")
            assertEquals(Anim.easeOutBack(x), Motion.easeOutBack(x), 0f, "outBack $x")
        }
    }

    @Test
    fun monotonicEasingsDoNotDecrease() {
        val monotonic =
            listOf(
                "linear" to Motion::easeLinear,
                "inQuad" to Motion::easeInQuad,
                "outQuad" to Motion::easeOutQuad,
                "inOutQuad" to Motion::easeInOutQuad,
                "inCubic" to Motion::easeInCubic,
                "outCubic" to Motion::easeOutCubic,
                "inOutCubic" to Motion::easeInOutCubic,
                "inQuart" to Motion::easeInQuart,
                "outQuart" to Motion::easeOutQuart,
                "inOutQuart" to Motion::easeInOutQuart,
                "inQuint" to Motion::easeInQuint,
                "outQuint" to Motion::easeOutQuint,
                "inOutQuint" to Motion::easeInOutQuint,
                "inSine" to Motion::easeInSine,
                "outSine" to Motion::easeOutSine,
                "inOutSine" to Motion::easeInOutSine,
                "inExpo" to Motion::easeInExpo,
                "outExpo" to Motion::easeOutExpo,
                "inOutExpo" to Motion::easeInOutExpo,
                "inCirc" to Motion::easeInCirc,
                "outCirc" to Motion::easeOutCirc,
                "inOutCirc" to Motion::easeInOutCirc,
                "softOut" to Motion::easeSoftOut,
            )

        for ((name, easing) in monotonic) {
            var previous = easing(0f)
            for (step in 1..100) {
                val current = easing(step.toFloat() / 100f)
                assertTrue(current >= previous - tolerance, "$name decreases at $step")
                previous = current
            }
        }
    }

    @Test
    fun springPropertiesHold() {
        assertEquals(0f, Motion.springAt(0f, 14f, 0.85f), tolerance)
        assertEquals(0f, Motion.springAt(-1f, 14f, 0.85f), tolerance)
        assertEquals(1f, Motion.springAt(10f, 14f, 0.85f), 0.000001f)
        assertEquals(1f, Motion.springAt(1f, 0f, 0.85f), tolerance)
        assertEquals(0f, Motion.springAt(0f, 0f, 0.85f), tolerance)
        for (t in listOf(0.1f, 0.5f, 1.3f)) {
            val expected = 1f - cos(14f * t)
            assertEquals(expected, Motion.springAt(t, 14f, 0f), tolerance, "undamped $t")
            assertEquals(expected, Motion.springAt(t, 14f, -2f), tolerance, "negative zeta $t")
        }
        for (step in 0..200) {
            val t = step.toFloat() / 100f
            assertTrue(Motion.springAt(t, 14f, 1.5f) <= 1f, "overdamped exceeds 1 at $t")
        }
        for (omega in listOf(0.5f, 6f, 14f, 40f)) {
            for (zeta in listOf(0f, 0.45f, 1f, 1.5f, 3f)) {
                for (t in listOf(0f, 0.01f, 0.5f, 2f, 10f)) {
                    val value = Motion.springAt(t, omega, zeta)
                    assertTrue(!value.isNaN(), "NaN at omega=$omega zeta=$zeta t=$t")
                }
            }
        }
        assertEquals(Motion.springMorph(1f), Motion.springPhase(2f, 9f, 0.85f), tolerance)
        assertEquals(0f, Motion.springPhase(-0.5f, 9f, 0.85f), tolerance)
    }

    @Test
    fun staggerWindowsStartAndEndWhereSpecified() {
        assertEquals(0f, Motion.staggerPhase(0f, 0, 5, 0.55f), tolerance)
        assertEquals(1f, Motion.staggerPhase(1f, 4, 5, 0.55f), tolerance)
        assertEquals(1f, Motion.staggerPhase(1f, 2, 1, 0.55f), tolerance)
        assertEquals(
            Motion.staggerPhase(1f, 0, 0, 0.55f),
            Motion.staggerPhase(1f, 0, 1, 0.55f),
            0f,
        )
        val centerStartsFirst = Motion.staggerPhaseCenter(0.01f, 2, 5, 0.5f)
        val edgeHasNotStarted = Motion.staggerPhaseCenter(0.01f, 0, 5, 0.5f)
        assertTrue(centerStartsFirst > 0f, "middle item starts first")
        assertEquals(0f, edgeHasNotStarted, tolerance)
        assertEquals(1f, Motion.staggerPhaseCenter(1f, 0, 5, 0.5f), tolerance)
    }

    @Test
    fun trackHoldsAndSettles() {
        val single = floatArrayOf(2.5f)
        assertEquals(2.5f, Motion.track(0f, floatArrayOf(0.3f), single, 9f, 0.85f), tolerance)
        assertEquals(2.5f, Motion.track(0.9f, floatArrayOf(0.3f), single, 9f, 0.85f), tolerance)
        val times = floatArrayOf(0f, 0.05f)
        val values = floatArrayOf(0f, 1f)
        assertEquals(0f, Motion.track(0f, times, values, 9f, 0.85f), tolerance)
        assertEquals(1f, Motion.track(1f, times, values, 9f, 0.85f), 0.002f)
        var threw = false
        try {
            Motion.track(0.5f, floatArrayOf(0f), floatArrayOf(0f, 1f), 9f, 0.85f)
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("non-zero size"))
            threw = true
        }
        assertTrue(threw, "mismatched track arrays throw")
    }

    @Test
    fun miscHelpersBehave() {
        assertEquals(5f, Motion.lerp(0f, 10f, 0.5f), tolerance)
        assertEquals(15f, Motion.lerp(0f, 10f, 1.5f), tolerance)
        assertEquals(50f, Motion.remap(0.5f, 0f, 1f, 0f, 100f), tolerance)
        assertEquals(0f, Motion.remap(-1f, 0f, 1f, 0f, 100f), tolerance)
        assertEquals(100f, Motion.remap(2f, 0f, 1f, 0f, 100f), tolerance)
        assertEquals(7f, Motion.remap(0.5f, 1f, 1f, 7f, 100f), tolerance)
        assertEquals(0.25f, Motion.quantize(0.3f, 4), tolerance)
        assertEquals(1f, Motion.quantize(1f, 4), tolerance)
        assertEquals(0.3f, Motion.quantize(0.3f, 0), tolerance)
        assertEquals(0.0005f, Motion.cubicBezier(0.0005f, 0f, 0f, 0f, 0f), tolerance)
        assertEquals(0f, Motion.cubicBezier(-1f, 0.2f, 1.4f, 0.35f, 1f), tolerance)
        assertEquals(1f, Motion.cubicBezier(2f, 0.2f, 1.4f, 0.35f, 1f), tolerance)
    }
}
