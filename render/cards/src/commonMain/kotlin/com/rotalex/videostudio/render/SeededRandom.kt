package com.rotalex.videostudio.render

private const val MULBERRY_INCREMENT: Long = 0x6D2B79F5L
private const val MASK_32: Long = 4294967295L
private const val SHIFT_FIRST: Int = 15
private const val SHIFT_SECOND: Int = 7
private const val SHIFT_SECOND_FACTOR: Long = 61L
private const val SHIFT_OUTPUT: Int = 14
private const val FOLD_SHIFT: Int = 32
private const val TWO_POW_32: Double = 4294967296.0
private const val HASH_GAMMA: Long = -7046029254386353131L
private const val HALF_THRESHOLD: Float = 0.5f

/**
 * Seeded deterministic RNG: mulberry32, implemented exactly from
 * the spec. The 32-bit state is held in a `Long` masked to 32 bits
 * (instead of a wrapping `Int`) because the fast-compose
 * interpreter has no binding for `ushr` on either `Int` or `Long`
 * (see `docs/fastcompose-api-probe.md`); `Long` `shr`/`and` are
 * bound and the masked arithmetic is bit-identical to the `Int`
 * formulation, same outputs for every seed. Same seed ⇒ same
 * sequence, any render order — the hard determinism rule.
 *
 * Presets should prefer the stateless [hash01] form (same
 * (seed, index) ⇒ same value in any call order).
 */
internal class SeededRandom(
    seed: Long,
) {

    private var state: Long = foldSeed(seed)

    /** Next value in [0, 1). Pure function of the generator state. */
    fun nextFloat(): Float {
        state = (state + MULBERRY_INCREMENT) and MASK_32
        var t = state
        t = ((t xor (t shr SHIFT_FIRST)) * (t or 1L)) and MASK_32
        val addend = ((t xor (t shr SHIFT_SECOND)) * (t or SHIFT_SECOND_FACTOR)) and MASK_32
        t = (t xor ((t + addend) and MASK_32)) and MASK_32
        val out = (t xor (t shr SHIFT_OUTPUT)) and MASK_32
        return (out.toDouble() / TWO_POW_32).toFloat()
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

        private fun foldSeed(seed: Long): Long {
            val low = seed and MASK_32
            val high = (seed shr FOLD_SHIFT) and MASK_32
            return low xor high
        }
    }
}
