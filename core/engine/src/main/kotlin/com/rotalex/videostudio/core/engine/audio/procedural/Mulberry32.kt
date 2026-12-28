package com.rotalex.videostudio.core.engine.audio.procedural

/**
 * mulberry32: small deterministic 32-bit PRNG (public-domain
 * algorithm by bryc, 2019). Same seed always yields the same
 * sequence on any JVM — the procedural sequencer's pattern and
 * noise excitation derive every random choice from instances of
 * this generator, so renders are byte-identical per (seed,
 * parameters). This is a uniformity generator for synthesis, not
 * a cryptographic or statistically certified source.
 */
class Mulberry32(
    seed: Long,
) {
    private var state: Int = seed.toInt()

    /** Next value in [0, 1). */
    fun nextFloat(): Float {
        val raw = nextBits()
        return (raw.toLong() and UNSIGNED_MASK).toDouble().toFloat() / TWO_POW_32_FLOAT
    }

    /** Next value in [0, bound). `bound <= 0` throws [IllegalArgumentException]. */
    fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound must be positive" }
        return (nextFloat().toDouble() * bound.toDouble()).toInt().coerceAtMost(bound - 1)
    }

    private fun nextBits(): Int {
        state += INCREMENT
        var t = state
        t = (t xor (t ushr SHIFT_FIRST)) * (t or 1)
        t += (t xor (t ushr SHIFT_SECOND)) * (t or SECOND_OR)
        return t xor (t ushr SHIFT_OUTPUT)
    }

    private companion object {
        const val INCREMENT: Int = -1640531527
        const val SHIFT_FIRST: Int = 15
        const val SHIFT_SECOND: Int = 7
        const val SECOND_OR: Int = 61
        const val SHIFT_OUTPUT: Int = 14
        const val UNSIGNED_MASK: Long = 4294967295L
        const val TWO_POW_32_FLOAT: Float = 4294967296f
    }
}
