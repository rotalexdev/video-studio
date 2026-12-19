package com.rotalex.videostudio.render

private const val MULBERRY_INCREMENT: Int = 0x6D2B79F5
private const val SHIFT_FIRST: Int = 15
private const val SHIFT_SECOND: Int = 7
private const val SHIFT_SECOND_FACTOR: Int = 61
private const val SHIFT_OUTPUT: Int = 14
private const val TWO_POW_32: Float = 4294967296f
private const val HASH_GAMMA: Long = -7046029254386353131L
private const val LONG_FOLD_SHIFT: Int = 32
private const val HALF_THRESHOLD: Float = 0.5f

/**
 * Seeded deterministic RNG: mulberry32, implemented exactly from
 * the spec (public-domain algorithm, state wraps mod 2^32 via
 * Kotlin `Int` overflow). Same seed ⇒ same sequence, any render
 * order — the hard determinism rule for cards.
 *
 * Presets should prefer the stateless [hash01] form (same
 * (seed, index) ⇒ same value in any call order).
 */
internal class SeededRandom(seed: Long) {

    private var state: Int = (seed xor (seed ushr LONG_FOLD_SHIFT)).toInt()

    /** Next value in [0, 1). Pure function of the generator state. */
    fun nextFloat(): Float {
        state += MULBERRY_INCREMENT
        var t = state
        t = (t xor (t ushr SHIFT_FIRST)) * (t or 1)
        t = t xor (t + ((t xor (t ushr SHIFT_SECOND)) * (t or SHIFT_SECOND_FACTOR)))
        return ((t xor (t ushr SHIFT_OUTPUT)).toUInt().toFloat()) / TWO_POW_32
    }

    /** Next value in [min, max). Pure function of the generator state. */
    fun nextFloat(
        min: Float,
        max: Float,
    ): Float = min + (max - min) * nextFloat()

    /**
     * Next value in [0, bound). `bound <= 0` throws
     * [IllegalArgumentException]. Uses `(nextFloat() * bound)`
     * clamped to `bound - 1` — a tiny modulo bias exists;
     * determinism matters here, uniformity proofs do not.
     */
    fun nextInt(bound: Int): Int {
        require(bound > 0) {
            "bound must be positive"
        }
        return (nextFloat() * bound.toFloat()).toInt().coerceAtMost(bound - 1)
    }

    /** Next boolean (`nextFloat() < 0.5`). Pure function of the generator state. */
    fun nextBoolean(): Boolean = nextFloat() < HALF_THRESHOLD

    companion object {
        /**
         * Stateless per-index hash in [0, 1): generates from
         * `seed + index * 0x9E3779B97F4A7C15` (Long wraparound
         * arithmetic) and returns the first `nextFloat()`. Same
         * (seed, index) ⇒ same value, any call order.
         */
        fun hash01(
            seed: Long,
            index: Int,
        ): Float = SeededRandom(seed + index.toLong() * HASH_GAMMA).nextFloat()
    }
}
