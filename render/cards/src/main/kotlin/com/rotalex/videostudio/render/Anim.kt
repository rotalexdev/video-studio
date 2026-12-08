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
