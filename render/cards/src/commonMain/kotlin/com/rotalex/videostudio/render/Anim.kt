package com.rotalex.videostudio.render

/**
 * Pure cue-local animation primitives (§13.4 golden rule): every
 * card animation is a function of cue-local phase (0..1 across the
 * cue) computed here — no clocks, no infinite transitions.
 */
internal object Anim {

    fun clamp01(x: Float): Float = x.coerceIn(0f, 1f)

    fun easeOutCubic(x: Float): Float {
        val c = clamp01(x)
        val inverse = 1f - c
        return 1f - inverse * inverse * inverse
    }

    /** Exit curve: slow start, accelerating away. */
    fun easeInCubic(x: Float): Float {
        val c = clamp01(x)
        return c * c * c
    }

    /** Move curve: slow at both anchored ends, fast in the middle. */
    fun easeInOutCubic(x: Float): Float {
        val c = clamp01(x)
        return if (c < 0.5f) {
            4f * c * c * c
        } else {
            val inverse = -2f * c + 2f
            1f - inverse * inverse * inverse / 2f
        }
    }

    /**
     * Overshoot curve for hero arrivals only: rises past 1.0 by at
     * most ~10% and settles (the deterministic stand-in for a
     * spring in a frame-exact renderer). Never for exits or fades.
     */
    fun easeOutBack(x: Float): Float {
        val c = clamp01(x)
        val shifted = c - 1f
        return 1f + (BACK_OVERSHOOT + 1f) * shifted * shifted * shifted + BACK_OVERSHOOT * shifted * shifted
    }

    /**
     * Eased local progress of item [index] of [count] in a staggered
     * group: each item gets a [span]-wide window, windows spread so
     * the last item finishes exactly at phase 1.
     */
    fun staggered(
        phase: Float,
        index: Int,
        count: Int,
        span: Float = 0.55f,
    ): Float {
        if (count <= 1) {
            return eased(phase, 0f, span.coerceIn(0f, 1f))
        }
        val start = index * (1f - span) / (count - 1)
        return eased(phase, start, start + span)
    }

    private const val BACK_OVERSHOOT: Float = 1.70158f

    fun segment(phase: Float, start: Float, end: Float): Float =
        if (end <= start) {
            if (phase >= end) 1f else 0f
        } else {
            clamp01((phase - start) / (end - start))
        }

    fun eased(phase: Float, start: Float, end: Float): Float =
        easeOutCubic(segment(phase, start, end))

    /**
     * Rotation angle in degrees for a card flipping on its vertical
     * axis during [start]..[end] of the cue: 0 is the front face
     * square-on, 180 the back face square-on. Pure phase math; the
     * caller counter-rotates the back face by 180 degrees.
     */
    fun flipAngle(
        phase: Float,
        start: Float,
        end: Float,
    ): Float = FLIP_HALF_TURN_DEGREES * eased(phase, start, end)

    /**
     * True while [angleDeg] presents the front face to the viewer
     * (normalized angle within 90 degrees of square-on).
     */
    fun facingFront(angleDeg: Float): Boolean {
        val normalized = ((angleDeg % FULL_TURN_DEGREES) + FULL_TURN_DEGREES) % FULL_TURN_DEGREES
        return normalized <= EDGE_ON_DEGREES || normalized >= FULL_TURN_DEGREES - EDGE_ON_DEGREES
    }

    private const val FLIP_HALF_TURN_DEGREES: Float = 180f
    private const val FULL_TURN_DEGREES: Float = 360f
    private const val EDGE_ON_DEGREES: Float = 90f
}

internal object CountAnimator {
    /**
     * Counts a numeric token up over the cue: strips `%`/thousands
     * separators, interpolates 0 → value with ease-out over the first
     * 80% of the phase, and re-formats with `.` thousands grouping.
     * Unparseable tokens render unchanged.
     */
    fun animateCount(raw: String, phase: Float): String {
        val suffix = if (raw.endsWith("%")) "%" else ""
        val value = raw.removeSuffix("%").replace(".", "").replace(",", ".").toDoubleOrNull()
            ?: return raw
        val shown = (value * Anim.easeOutCubic(Anim.segment(phase, 0f, 0.8f))).toInt()
        return groupThousands(shown) + suffix
    }

    private fun groupThousands(value: Int): String {
        val digits = value.toString()
        val out = StringBuilder()
        digits.forEachIndexed { index, char ->
            if (index > 0 && (digits.length - index) % 3 == 0) out.append('.')
            out.append(char)
        }
        return out.toString()
    }
}
