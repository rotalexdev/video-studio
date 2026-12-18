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
        val shown = (value * easeOutCubic(segment(phase, 0f, 0.8f))).toInt()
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
