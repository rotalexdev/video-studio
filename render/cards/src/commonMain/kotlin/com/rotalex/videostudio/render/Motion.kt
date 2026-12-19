package com.rotalex.videostudio.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure motion core: closed-form springs, the wider easing library,
 * segment/stagger helpers and keyframe tracks (§5 of the motion
 * spec). Every function here is a pure function of its inputs —
 * no clocks, no carried state, no runtime animation — so cards can
 * sample them from cue-local `phase` exactly like [Anim] values.
 * Nothing here duplicates an [Anim] primitive with different
 * semantics: `easeInCubic`/`easeOutCubic`/`easeInOutCubic`/
 * `easeOutBack` delegate to [Anim] (bit-identical by construction),
 * `segment` delegates to [Anim.segment], and `clamp01` is reused
 * through [Anim.clamp01]. [Anim.staggered] is untouched; the
 * `staggerPhase*` primitives here are the raw (uneased) windows.
 *
 * Two families exist (spec §5.1): the *phase family* (`springPhase`
 * and presets) is what cards call — normalized springs evaluated as
 * the seconds spring at `t = phase` with `ω = omegaT`; the
 * *seconds family* (`springAt`) is for engine/editor code that
 * knows real durations.
 */
@Suppress("TooManyFunctions")
internal object Motion {

    // ---- springs (seconds family) ----

    /**
     * Unit step response of a damped harmonic oscillator starting
     * at rest at 0 with target 1, evaluated in closed form (no
     * integration). Pure function of its inputs.
     *
     * Ranges and out-of-range behavior:
     * - `tSeconds <= 0` ⇒ `0` (negative time clamped, never
     *   extrapolated).
     * - `omega <= 0` ⇒ instant step (`1` for any `tSeconds > 0`).
     * - `zeta < 0` ⇒ clamped to `0` (undamped: `1 − cos(ωt)`).
     * - `|zeta − 1| < 1e-6` takes the critically damped branch.
     * - Large `tSeconds` settles to `1` (exponential underflow is
     *   fine); no NaN for any finite input.
     *
     * Seconds-family presets (ω rad/s, ζ): MORPH (14, 0.85),
     * FAST (22, 0.90), SLOW (8, 0.95), SOFT (10, 0.70), CAM (6, 1.00),
     * BOUNCY (16, 0.45).
     */
    fun springAt(
        tSeconds: Float,
        omega: Float,
        zeta: Float,
    ): Float {
        val z = zeta.coerceAtLeast(0f).toDouble()
        val w = omega.toDouble()
        val t = tSeconds.toDouble()
        return when {
            tSeconds <= 0f -> 0f
            omega <= 0f -> 1f
            abs(z - 1.0) < CRITICAL_EPSILON -> {
                val wt = w * t
                (1.0 - exp(-wt) * (1.0 + wt)).toFloat()
            }
            z < 1.0 -> {
                val wd = w * sqrt(1.0 - z * z)
                val decay = exp(-z * w * t)
                val oscillation = cos(wd * t) + (z * w / wd) * sin(wd * t)
                (1.0 - decay * oscillation).toFloat()
            }
            else -> {
                val s = sqrt(z * z - 1.0)
                val r1 = -w * (z - s)
                val r2 = -w * (z + s)
                (1.0 + (r2 * exp(r1 * t) - r1 * exp(r2 * t)) / (r1 - r2)).toFloat()
            }
        }
    }

    /**
     * Phase-family spring: `springAt(clamp01(phase), omegaT, zeta)`.
     * `omegaT` is the dimensionless ω·duration. Pure function of
     * its inputs; `phase` outside 0..1 is clamped (springs never
     * extrapolate past the cue).
     */
    fun springPhase(
        phase: Float,
        omegaT: Float,
        zeta: Float,
    ): Float = springAt(Anim.clamp01(phase), omegaT, zeta)

    /** Morph preset: `omegaT = 9`, `zeta = 0.85` (slight overshoot). Pure function of `phase`. */
    fun springMorph(phase: Float): Float = springPhase(phase, MORPH_OMEGA_T, MORPH_ZETA)

    /** Soft preset: `omegaT = 7`, `zeta = 0.65` (visible overshoot). Pure function of `phase`. */
    fun springSoft(phase: Float): Float = springPhase(phase, SOFT_OMEGA_T, SOFT_ZETA)

    /** Snap preset: `omegaT = 12`, `zeta = 0.55` (strong overshoot). Pure function of `phase`. */
    fun springSnap(phase: Float): Float = springPhase(phase, SNAP_OMEGA_T, SNAP_ZETA)

    /** Settle preset: `omegaT = 8`, `zeta = 1.0` (critical, no overshoot). Pure function of `phase`. */
    fun springSettle(phase: Float): Float = springPhase(phase, SETTLE_OMEGA_T, SETTLE_ZETA)

    /**
     * Keyframe track as a pure sum of step responses:
     * `values[0] + Σ (values[i] − values[i−1]) · springAt(phase − times[i], omegaT, zeta)`.
     * `times` must be strictly increasing; `times[0]` may be > 0
     * (value holds `values[0]` before it). Mismatched or empty
     * arrays throw [IllegalArgumentException] (fail loud; cards
     * must never pass them). Pure function of its inputs.
     */
    fun track(
        phase: Float,
        times: FloatArray,
        values: FloatArray,
        omegaT: Float,
        zeta: Float,
    ): Float {
        require(times.size == values.size && times.isNotEmpty()) {
            "times and values must have the same non-zero size"
        }
        var result = values[0]
        for (index in 1 until values.size) {
            val delta = values[index] - values[index - 1]
            result += delta * springAt(phase - times[index], omegaT, zeta)
        }
        return result
    }

    // ---- easings: f(0)=0, f(1)=1 exactly, input clamped to 0..1 ----

    /** Identity easing. Pure function of clamped `x`. */
    fun easeLinear(x: Float): Float = Anim.clamp01(x)

    /** Quadratic ease-in. Pure function of clamped `x`. */
    fun easeInQuad(x: Float): Float {
        val c = Anim.clamp01(x)
        return c * c
    }

    /** Quadratic ease-out. Pure function of clamped `x`. */
    fun easeOutQuad(x: Float): Float {
        val c = Anim.clamp01(x)
        val inverse = 1f - c
        return 1f - inverse * inverse
    }

    /** Quadratic ease-in-out. Pure function of clamped `x`. */
    fun easeInOutQuad(x: Float): Float {
        val c = Anim.clamp01(x)
        return if (c < HALF) {
            2f * c * c
        } else {
            val inverse = 2f * (1f - c)
            1f - inverse * inverse / 2f
        }
    }

    /** Cubic ease-in. Identical to [Anim.easeInCubic] by delegation. Pure function of clamped `x`. */
    fun easeInCubic(x: Float): Float = Anim.easeInCubic(x)

    /** Cubic ease-out. Identical to [Anim.easeOutCubic] by delegation. Pure function of clamped `x`. */
    fun easeOutCubic(x: Float): Float = Anim.easeOutCubic(x)

    /** Cubic ease-in-out. Identical to [Anim.easeInOutCubic] by delegation. Pure function of clamped `x`. */
    fun easeInOutCubic(x: Float): Float = Anim.easeInOutCubic(x)

    /** Quartic ease-in. Pure function of clamped `x`. */
    fun easeInQuart(x: Float): Float {
        val c = Anim.clamp01(x)
        val squared = c * c
        return squared * squared
    }

    /** Quartic ease-out. Pure function of clamped `x`. */
    fun easeOutQuart(x: Float): Float {
        val c = Anim.clamp01(x)
        val inverse = 1f - c
        val squared = inverse * inverse
        return 1f - squared * squared
    }

    /** Quartic ease-in-out. Pure function of clamped `x`. */
    fun easeInOutQuart(x: Float): Float {
        val c = Anim.clamp01(x)
        return if (c < HALF) {
            val squared = c * c
            EIGHT * squared * squared
        } else {
            val inverse = 2f * (1f - c)
            val squared = inverse * inverse
            1f - squared * squared / 2f
        }
    }

    /** Quintic ease-in. Pure function of clamped `x`. */
    fun easeInQuint(x: Float): Float {
        val c = Anim.clamp01(x)
        val squared = c * c
        return squared * squared * c
    }

    /** Quintic ease-out. Pure function of clamped `x`. */
    fun easeOutQuint(x: Float): Float {
        val c = Anim.clamp01(x)
        val inverse = 1f - c
        val squared = inverse * inverse
        return 1f - squared * squared * inverse
    }

    /** Quintic ease-in-out. Pure function of clamped `x`. */
    fun easeInOutQuint(x: Float): Float {
        val c = Anim.clamp01(x)
        return if (c < HALF) {
            val squared = c * c
            SIXTEEN * squared * squared * c
        } else {
            val inverse = 2f * (1f - c)
            val squared = inverse * inverse
            1f - squared * squared * inverse / 2f
        }
    }

    /** Sine ease-in. Pure function of clamped `x`. */
    fun easeInSine(x: Float): Float {
        val c = Anim.clamp01(x)
        return 1f - cos(c * HALF_PI)
    }

    /** Sine ease-out. Pure function of clamped `x`. */
    fun easeOutSine(x: Float): Float {
        val c = Anim.clamp01(x)
        return sin(c * HALF_PI)
    }

    /** Sine ease-in-out. Pure function of clamped `x`. */
    fun easeInOutSine(x: Float): Float {
        val c = Anim.clamp01(x)
        return -(cos(c * PI).toFloat() - 1f) / 2f
    }

    /** Exponential ease-in. Pure function of clamped `x`. */
    fun easeInExpo(x: Float): Float {
        val c = Anim.clamp01(x)
        return if (c == 0f) {
            0f
        } else {
            TWO.pow(TEN * c - TEN)
        }
    }

    /** Exponential ease-out. Pure function of clamped `x`. */
    fun easeOutExpo(x: Float): Float {
        val c = Anim.clamp01(x)
        return if (c == 1f) {
            1f
        } else {
            1f - TWO.pow(-TEN * c)
        }
    }

    /** Exponential ease-in-out. Pure function of clamped `x`. */
    fun easeInOutExpo(x: Float): Float {
        val c = Anim.clamp01(x)
        return when {
            c == 0f -> 0f
            c == 1f -> 1f
            c < HALF -> TWO.pow(TWENTY * c - TEN) / 2f
            else -> (2f - TWO.pow(-TWENTY * c + TEN)) / 2f
        }
    }

    /** Circular ease-in. Pure function of clamped `x`. */
    fun easeInCirc(x: Float): Float {
        val c = Anim.clamp01(x)
        return 1f - sqrt(1f - c * c)
    }

    /** Circular ease-out. Pure function of clamped `x`. */
    fun easeOutCirc(x: Float): Float {
        val c = Anim.clamp01(x)
        val shifted = c - 1f
        return sqrt(1f - shifted * shifted)
    }

    /** Circular ease-in-out. Pure function of clamped `x`. */
    fun easeInOutCirc(x: Float): Float {
        val c = Anim.clamp01(x)
        return if (c < HALF) {
            val doubled = 2f * c
            (1f - sqrt(1f - doubled * doubled)) / 2f
        } else {
            val inverse = 2f * (1f - c)
            (sqrt(1f - inverse * inverse) + 1f) / 2f
        }
    }

    /**
     * Back ease-in (s = 1.70158). Output legitimately goes negative
     * near the start; not clamped. Pure function of clamped `x`.
     */
    fun easeInBack(x: Float): Float {
        val c = Anim.clamp01(x)
        return (BACK_S + 1f) * c * c * c - BACK_S * c * c
    }

    /**
     * Back ease-out. Identical to [Anim.easeOutBack] by delegation
     * (peaks ≈ 1.1000 near x ≈ 0.70; output not clamped). Pure
     * function of clamped `x`.
     */
    fun easeOutBack(x: Float): Float = Anim.easeOutBack(x)

    /** Back ease-in-out (s₂ = s·1.525). Output legitimately exits [0,1]. Pure function of clamped `x`. */
    fun easeInOutBack(x: Float): Float {
        val c = Anim.clamp01(x)
        return if (c < HALF) {
            val doubled = 2f * c
            doubled * doubled * ((BACK_S2 + 1f) * doubled - BACK_S2) / 2f
        } else {
            val shifted = 2f * c - 2f
            (shifted * shifted * ((BACK_S2 + 1f) * shifted + BACK_S2) + 2f) / 2f
        }
    }

    /** Bounce ease-out (n1 = 7.5625, d1 = 2.75). Pure function of clamped `x`. */
    fun easeOutBounce(x: Float): Float {
        val c = Anim.clamp01(x)
        return when {
            c < 1f / BOUNCE_D1 -> BOUNCE_N1 * c * c
            c < 2f / BOUNCE_D1 -> {
                val shifted = c - BOUNCE_S1 / BOUNCE_D1
                BOUNCE_N1 * shifted * shifted + BOUNCE_R1
            }
            c < BOUNCE_T3 / BOUNCE_D1 -> {
                val shifted = c - BOUNCE_S2 / BOUNCE_D1
                BOUNCE_N1 * shifted * shifted + BOUNCE_R2
            }
            else -> {
                val shifted = c - BOUNCE_S3 / BOUNCE_D1
                BOUNCE_N1 * shifted * shifted + BOUNCE_R3
            }
        }
    }

    /** Bounce ease-in: `1 − easeOutBounce(1 − x)`. Pure function of clamped `x`. */
    fun easeInBounce(x: Float): Float {
        val c = Anim.clamp01(x)
        return 1f - easeOutBounce(1f - c)
    }

    /** Bounce ease-in-out. Pure function of clamped `x`. */
    fun easeInOutBounce(x: Float): Float {
        val c = Anim.clamp01(x)
        return if (c < HALF) {
            (1f - easeOutBounce(1f - 2f * c)) / 2f
        } else {
            (1f + easeOutBounce(2f * c - 1f)) / 2f
        }
    }

    /**
     * Elastic ease-out. Output legitimately exits [0,1]; not
     * clamped. Pure function of clamped `x`.
     */
    fun easeOutElastic(x: Float): Float {
        val c = Anim.clamp01(x)
        return when {
            c == 0f -> 0f
            c == 1f -> 1f
            else -> TWO.pow(-TEN * c) * sin((TEN * c - ELASTIC_OUT_OFFSET) * TWO_PI_OVER_3) + 1f
        }
    }

    /** Elastic ease-in. Output legitimately exits [0,1]. Pure function of clamped `x`. */
    fun easeInElastic(x: Float): Float {
        val c = Anim.clamp01(x)
        return when {
            c == 0f -> 0f
            c == 1f -> 1f
            else -> -TWO.pow(TEN * c - TEN) * sin((TEN * c - ELASTIC_IN_OFFSET) * TWO_PI_OVER_3)
        }
    }

    /** Elastic ease-in-out. Output legitimately exits [0,1]. Pure function of clamped `x`. */
    fun easeInOutElastic(x: Float): Float {
        val c = Anim.clamp01(x)
        return when {
            c == 0f -> 0f
            c == 1f -> 1f
            c < HALF -> {
                val sine = sin((TWENTY * c - ELASTIC_INOUT_OFFSET) * TWO_PI_OVER_4_5)
                -(TWO.pow(TWENTY * c - TEN) * sine) / 2f
            }
            else -> {
                val sine = sin((TWENTY * c - ELASTIC_INOUT_OFFSET) * TWO_PI_OVER_4_5)
                (TWO.pow(-TWENTY * c + TEN) * sine) / 2f + 1f
            }
        }
    }

    /**
     * CSS cubic-bezier timing function with P0 = (0,0), P3 = (1,1).
     * `x1`/`x2` are clamped to [0,1] (CSS rule); `y1`/`y2` are
     * unclamped (overshoot allowed). `x <= 0` ⇒ `0` and `x >= 1` ⇒
     * `1` exactly. Solves Bx(t) = x by Newton–Raphson from t = x
     * (max 8 iterations; derivative below 1e-6 falls back to
     * bisection, 32 iterations). Pure function of its inputs.
     */
    fun cubicBezier(
        x: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
    ): Float {
        val clampedX = Anim.clamp01(x)
        return if (clampedX == 0f) {
            0f
        } else if (clampedX == 1f) {
            1f
        } else {
            solveCubicBezier(clampedX, x1, y1, x2, y2)
        }
    }

    private fun solveCubicBezier(
        clampedX: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
    ): Float {
        val cx = clampedX.toDouble()
        val cx1 = x1.coerceIn(0f, 1f).toDouble()
        val cx2 = x2.coerceIn(0f, 1f).toDouble()
        var t = cx
        var converged = false
        var useBisection = false
        var iteration = 0
        while (iteration < NEWTON_MAX_ITERATIONS && !converged && !useBisection) {
            val derivative = cubicDerivativeX(t, cx1, cx2)
            if (abs(derivative) < BEZIER_EPSILON) {
                useBisection = true
            } else {
                val error = cubicX(t, cx1, cx2) - cx
                if (abs(error) < BEZIER_EPSILON) {
                    converged = true
                } else {
                    t = (t - error / derivative).coerceIn(0.0, 1.0)
                }
            }
            iteration++
        }
        if (useBisection) {
            var low = 0.0
            var high = 1.0
            var round = 0
            while (round < BISECTION_MAX_ITERATIONS) {
                val mid = (low + high) / 2.0
                if (cubicX(mid, cx1, cx2) < cx) {
                    low = mid
                } else {
                    high = mid
                }
                round++
            }
            t = (low + high) / 2.0
        }
        return cubicY(t, y1.toDouble(), y2.toDouble()).toFloat()
    }

    /** Overshoot preset: `cubicBezier(0.20, 1.40, 0.35, 1.00)`. Pure function of clamped `x`. */
    fun easeOvershoot(x: Float): Float =
        cubicBezier(x, OVERSHOOT_X1, OVERSHOOT_Y1, OVERSHOOT_X2, OVERSHOOT_Y2)

    /** Soft-out preset: `cubicBezier(0.16, 1.00, 0.30, 1.00)`. Pure function of clamped `x`. */
    fun easeSoftOut(x: Float): Float =
        cubicBezier(x, SOFT_OUT_X1, SOFT_OUT_Y1, SOFT_OUT_X2, SOFT_OUT_Y2)

    /** Settle preset: `cubicBezier(0.34, 1.30, 0.64, 1.00)`. Pure function of clamped `x`. */
    fun easeSettle(x: Float): Float =
        cubicBezier(x, SETTLE_X1, SETTLE_Y1, SETTLE_X2, SETTLE_Y2)

    private fun cubicX(
        t: Double,
        x1: Double,
        x2: Double,
    ): Double {
        val inverse = 1.0 - t
        return THREE_D * inverse * inverse * t * x1 +
            THREE_D * inverse * t * t * x2 +
            t * t * t
    }

    private fun cubicY(
        t: Double,
        y1: Double,
        y2: Double,
    ): Double {
        val inverse = 1.0 - t
        return THREE_D * inverse * inverse * t * y1 +
            THREE_D * inverse * t * t * y2 +
            t * t * t
    }

    private fun cubicDerivativeX(
        t: Double,
        x1: Double,
        x2: Double,
    ): Double {
        val inverse = 1.0 - t
        return THREE_D * inverse * inverse * x1 +
            SIX_D * inverse * t * (x2 - x1) +
            THREE_D * t * t * (1.0 - x2)
    }

    // ---- segment / stagger / misc ----

    /**
     * Local progress of `phase` inside [start]..[end], clamped to
     * 0..1. Identical semantics to [Anim.segment] (including
     * `end <= start` ⇒ step at `end`) by delegation. Pure function
     * of its inputs.
     */
    fun segment(
        phase: Float,
        start: Float,
        end: Float,
    ): Float = Anim.segment(phase, start, end)

    /**
     * Raw (uneased) staggered window progress. This deliberately
     * differs from [Anim.staggered], which returns the same window
     * math already eased with easeOutCubic and a default span of
     * 0.55: `Anim.staggered` stays untouched for current cards;
     * `staggerPhase` is the composable primitive future presets
     * feed into any easing or spring. Do not "unify" them.
     *
     * Each of `count` items animates over a window of length
     * `span`, starts evenly distributed so the last item ends
     * exactly at phase 1. Guards: `count < 1` treated as 1;
     * `index` clamped to `0..count−1`; `span` clamped to
     * `0.01..1`. Pure function of its inputs.
     */
    fun staggerPhase(
        phase: Float,
        index: Int,
        count: Int,
        span: Float,
    ): Float {
        val safeCount = count.coerceAtLeast(1)
        val safeIndex = index.coerceIn(0, safeCount - 1)
        val safeSpan = span.coerceIn(MIN_SPAN, 1f)
        val start = if (safeCount <= 1) {
            0f
        } else {
            (1f - safeSpan) * safeIndex.toFloat() / (safeCount - 1).toFloat()
        }
        return segment(phase, start, start + safeSpan)
    }

    /**
     * Center-out variant of [staggerPhase]: items start in order of
     * distance from the center (`|index − (count−1)/2|` ascending,
     * ties broken by lower index first), so the middle item starts
     * first for odd counts. Same guards as [staggerPhase]. Pure
     * function of its inputs.
     */
    fun staggerPhaseCenter(
        phase: Float,
        index: Int,
        count: Int,
        span: Float,
    ): Float {
        val safeCount = count.coerceAtLeast(1)
        val safeIndex = index.coerceIn(0, safeCount - 1)
        var rank = 0
        for (other in 0 until safeCount) {
            if (comesEarlier(other, safeIndex, safeCount)) {
                rank++
            }
        }
        return staggerPhase(phase, rank, safeCount, span)
    }

    private fun comesEarlier(
        candidate: Int,
        index: Int,
        count: Int,
    ): Boolean {
        val center = (count - 1).toFloat() / 2f
        val candidateDistance = abs(candidate.toFloat() - center)
        val indexDistance = abs(index.toFloat() - center)
        return candidateDistance < indexDistance ||
            (candidateDistance == indexDistance && candidate < index)
    }

    /**
     * Linear interpolation `a + (b − a) · t`. `t` is NOT clamped —
     * overshoot (`t > 1`) is a feature. Pure function of its inputs.
     */
    fun lerp(
        a: Float,
        b: Float,
        t: Float,
    ): Float = a + (b - a) * t

    /**
     * Linear map of `x` from [inMin]..[inMax] to [outMin]..[outMax]
     * with the input clamped to the input range. Swapped ranges
     * (`inMax < inMin`) map consistently; `inMax == inMin` yields
     * `outMin`. Pure function of its inputs.
     */
    fun remap(
        x: Float,
        inMin: Float,
        inMax: Float,
        outMin: Float,
        outMax: Float,
    ): Float {
        if (inMax == inMin) {
            return outMin
        }
        val low = minOf(inMin, inMax)
        val high = maxOf(inMin, inMax)
        val clamped = x.coerceIn(low, high)
        val t = (clamped - inMin) / (inMax - inMin)
        return outMin + (outMax - outMin) * t
    }

    /**
     * Quantizes phase into `steps` equal steps (stepped /
     * stop-motion timing): `floor(clamp01(phase) · steps) / steps`,
     * with `phase >= 1` ⇒ `1` exactly. `steps < 1` leaves `phase`
     * unchanged. This quantizes phase, not absolute time — e.g.
     * steps = 12 at a 1 s cue gives a ≈12 fps look; a 2 s cue gives
     * ≈6 fps. Pure function of its inputs.
     */
    fun quantize(
        phase: Float,
        steps: Int,
    ): Float {
        return when {
            steps < 1 -> phase
            phase >= 1f -> 1f
            else -> {
                val clamped = Anim.clamp01(phase)
                val stepped = (clamped * steps.toFloat()).toInt()
                stepped.toFloat() / steps.toFloat()
            }
        }
    }

    private const val THREE_D: Double = 3.0
    private const val SIX_D: Double = 6.0
    private const val CRITICAL_EPSILON: Double = 0.000001
    private const val BEZIER_EPSILON: Double = 0.000001
    private const val NEWTON_MAX_ITERATIONS: Int = 8
    private const val BISECTION_MAX_ITERATIONS: Int = 32

    private const val MORPH_OMEGA_T: Float = 9f
    private const val MORPH_ZETA: Float = 0.85f
    private const val SOFT_OMEGA_T: Float = 7f
    private const val SOFT_ZETA: Float = 0.65f
    private const val SNAP_OMEGA_T: Float = 12f
    private const val SNAP_ZETA: Float = 0.55f
    private const val SETTLE_OMEGA_T: Float = 8f
    private const val SETTLE_ZETA: Float = 1f

    private const val TWO: Float = 2f
    private const val TEN: Float = 10f
    private const val TWENTY: Float = 20f
    private const val EIGHT: Float = 8f
    private const val SIXTEEN: Float = 16f
    private const val HALF: Float = 0.5f
    private const val HALF_PI: Float = 1.5707963f

    private const val BACK_S: Float = 1.70158f
    private const val BACK_S2: Float = 2.5949095f

    private const val BOUNCE_N1: Float = 7.5625f
    private const val BOUNCE_D1: Float = 2.75f
    private const val BOUNCE_S1: Float = 1.5f
    private const val BOUNCE_S2: Float = 2.25f
    private const val BOUNCE_S3: Float = 2.625f
    private const val BOUNCE_T3: Float = 2.5f
    private const val BOUNCE_R1: Float = 0.75f
    private const val BOUNCE_R2: Float = 0.9375f
    private const val BOUNCE_R3: Float = 0.984375f

    private const val ELASTIC_OUT_OFFSET: Float = 0.75f
    private const val ELASTIC_IN_OFFSET: Float = 10.75f
    private const val ELASTIC_INOUT_OFFSET: Float = 11.125f
    private const val TWO_PI_OVER_3: Float = 2.0943951f
    private const val TWO_PI_OVER_4_5: Float = 1.3962634f

    private const val OVERSHOOT_X1: Float = 0.20f
    private const val OVERSHOOT_Y1: Float = 1.40f
    private const val OVERSHOOT_X2: Float = 0.35f
    private const val OVERSHOOT_Y2: Float = 1f
    private const val SOFT_OUT_X1: Float = 0.16f
    private const val SOFT_OUT_Y1: Float = 1f
    private const val SOFT_OUT_X2: Float = 0.30f
    private const val SOFT_OUT_Y2: Float = 1f
    private const val SETTLE_X1: Float = 0.34f
    private const val SETTLE_Y1: Float = 1.30f
    private const val SETTLE_X2: Float = 0.64f
    private const val SETTLE_Y2: Float = 1f

    private const val MIN_SPAN: Float = 0.01f
}
