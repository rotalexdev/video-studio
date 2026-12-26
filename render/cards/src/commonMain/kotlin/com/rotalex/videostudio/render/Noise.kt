package com.rotalex.videostudio.render

import kotlin.math.sqrt

/**
 * Pure noise core: 2D/3D simplex noise and fractal Brownian motion
 * (fBm) over it, a sibling of [Motion] with the same rules — every
 * output is a pure function of the inputs, no clocks, no carried
 * state, no arrays and interpreter-safe (no `ushr`, no reflection,
 * no `java.*`).
 *
 * Algorithm: Stefan Gustavson, "Simplex noise demystified"
 * (Linköping University, 2005) — the published skewed-lattice
 * simplex construction with the 12-direction gradient table, radius
 * 0.5 (2D) / 0.6 (3D) kernels and 70x / 32x output scaling. This is
 * an independent Kotlin implementation written for this repo; no
 * third-party source was copied.
 *
 * Permutation: per lookup, `(hash01(seed, i mod 256) * 256).toInt()`
 * on [SeededRandom.hash01], so the mapping is a deterministic
 * seed-derived pseudo-permutation that may repeat values. Continuity,
 * range, determinism and seed sensitivity hold; only the reference
 * table's exact gradient distribution does not. Cost per sample: 6
 * hash lookups (2D) or 11 (3D), times the octave count for fBm — or,
 * via [permTable] plus the table overloads, one array read per
 * lookup after 256 hash lookups per table.
 *
 * Ranges: every function returns values hard-clamped to [-1, 1]
 * after the published scaling; dense sweeps land in roughly
 * [-0.97, 0.99] with mean ~0. Out-of-range fBm inputs are clamped,
 * not rejected: octaves to 1..8, lacunarity to 1..8, gain to 0..1.
 */
@Suppress("TooManyFunctions")
internal object Noise {
    /** 2D simplex noise at (x, y) for [seed], clamped to [-1, 1]. Pure function of its inputs. */
    fun noise2(
        seed: Long,
        x: Float,
        y: Float,
    ): Float = noise2Raw(seed, null, x.toDouble(), y.toDouble()).toFloat()

    /** 3D simplex noise at (x, y, z) for [seed], clamped to [-1, 1]. Pure function of its inputs. */
    fun noise3(
        seed: Long,
        x: Float,
        y: Float,
        z: Float,
    ): Float = noise3Raw(seed, null, x.toDouble(), y.toDouble(), z.toDouble()).toFloat()

    /**
     * The 256-entry permutation table for [seed] as hash values in
     * [0, 1): `permTable(seed)[i]` is `hash01(seed, i)`. Building
     * it costs 256 hash lookups once; the table overloads below
     * then evaluate samples with array reads only, which is the
     * form hot loops (per-frame fields) should use — the
     * fast-compose interpreter stops code running over 2 seconds
     * without a pause, and per-sample hash lookups blow that
     * budget long before arithmetic does. Pure function of [seed].
     */
    fun permTable(seed: Long): FloatArray {
        val table = FloatArray(PERM_SIZE)
        var index = ZERO_INT
        while (index < PERM_SIZE) {
            table[index] = SeededRandom.hash01(seed, index)
            index++
        }
        return table
    }

    /** 2D simplex noise from a [permTable]: identical outputs to the seed overload for the table's seed. */
    fun noise2(
        table: FloatArray,
        x: Float,
        y: Float,
    ): Float = noise2Raw(ZERO_LONG, table, x.toDouble(), y.toDouble()).toFloat()

    /** 3D simplex noise from a [permTable]: identical outputs to the seed overload for the table's seed. */
    fun noise3(
        table: FloatArray,
        x: Float,
        y: Float,
        z: Float,
    ): Float = noise3Raw(ZERO_LONG, table, x.toDouble(), y.toDouble(), z.toDouble()).toFloat()

    /**
     * 2D fractal Brownian motion: sum of [noise2] octaves at
     * frequency `lacunarity^i` and amplitude `gain^i`, divided by
     * the amplitude sum so the result stays in [-1, 1]. Octaves are
     * clamped to 1..8, lacunarity to 1..8, gain to 0..1. Pure
     * function of its inputs.
     */
    @Suppress("LongParameterList")
    fun fbm2(
        seed: Long,
        x: Float,
        y: Float,
        octaves: Int,
        lacunarity: Float,
        gain: Float,
    ): Float {
        val safeOctaves = octaves.coerceIn(MIN_OCTAVES, MAX_OCTAVES)
        val safeLacunarity = lacunarity.toDouble().coerceIn(MIN_LACUNARITY, MAX_LACUNARITY)
        val safeGain = gain.toDouble().coerceIn(MIN_GAIN, MAX_GAIN)
        val xd = x.toDouble()
        val yd = y.toDouble()
        var total = ZERO
        var norm = ZERO
        var amplitude = ONE
        var frequency = ONE
        var octave = ZERO_INT
        while (octave < safeOctaves) {
            total += noise2Raw(seed, null, xd * frequency, yd * frequency) * amplitude
            norm += amplitude
            frequency *= safeLacunarity
            amplitude *= safeGain
            octave += ONE_INT
        }
        return (total / norm).coerceIn(-ONE, ONE).toFloat()
    }

    /**
     * 3D fractal Brownian motion: same normalization and clamps as
     * [fbm2], summing [noise3] octaves. Pure function of its inputs.
     */
    @Suppress("LongParameterList")
    fun fbm3(
        seed: Long,
        x: Float,
        y: Float,
        z: Float,
        octaves: Int,
        lacunarity: Float,
        gain: Float,
    ): Float {
        val safeOctaves = octaves.coerceIn(MIN_OCTAVES, MAX_OCTAVES)
        val safeLacunarity = lacunarity.toDouble().coerceIn(MIN_LACUNARITY, MAX_LACUNARITY)
        val safeGain = gain.toDouble().coerceIn(MIN_GAIN, MAX_GAIN)
        val xd = x.toDouble()
        val yd = y.toDouble()
        val zd = z.toDouble()
        var total = ZERO
        var norm = ZERO
        var amplitude = ONE
        var frequency = ONE
        var octave = ZERO_INT
        while (octave < safeOctaves) {
            total += noise3Raw(seed, null, xd * frequency, yd * frequency, zd * frequency) * amplitude
            norm += amplitude
            frequency *= safeLacunarity
            amplitude *= safeGain
            octave += ONE_INT
        }
        return (total / norm).coerceIn(-ONE, ONE).toFloat()
    }

    private fun noise2Raw(
        seed: Long,
        table: FloatArray?,
        x: Double,
        y: Double,
    ): Double {
        val skewed = (x + y) * F2
        val i = floorInt(x + skewed)
        val j = floorInt(y + skewed)
        val unskew = (i + j).toDouble() * G2
        val x0 = x - (i.toDouble() - unskew)
        val y0 = y - (j.toDouble() - unskew)
        val i1 = if (x0 > y0) ONE_INT else ZERO_INT
        val j1 = if (x0 > y0) ZERO_INT else ONE_INT
        val x1 = x0 - i1.toDouble() + G2
        val y1 = y0 - j1.toDouble() + G2
        val x2 = x0 - ONE + TWO * G2
        val y2 = y0 - ONE + TWO * G2
        val ii = wrapIndex(i)
        val jj = wrapIndex(j)
        val gi0 = perm(seed, table, ii + perm(seed, table, jj)) % GRADIENT_COUNT
        val gi1 = perm(seed, table, ii + i1 + perm(seed, table, jj + j1)) % GRADIENT_COUNT
        val gi2 = perm(seed, table, ii + ONE_INT + perm(seed, table, jj + ONE_INT)) % GRADIENT_COUNT
        var sum = ZERO
        var t0 = KERNEL_2D - x0 * x0 - y0 * y0
        if (t0 > ZERO) {
            t0 *= t0
            sum += t0 * t0 * gradDot(gi0, x0, y0, ZERO)
        }
        var t1 = KERNEL_2D - x1 * x1 - y1 * y1
        if (t1 > ZERO) {
            t1 *= t1
            sum += t1 * t1 * gradDot(gi1, x1, y1, ZERO)
        }
        var t2 = KERNEL_2D - x2 * x2 - y2 * y2
        if (t2 > ZERO) {
            t2 *= t2
            sum += t2 * t2 * gradDot(gi2, x2, y2, ZERO)
        }
        return (SCALE_2D * sum).coerceIn(-ONE, ONE)
    }

    @Suppress("LongMethod")
    private fun noise3Raw(
        seed: Long,
        table: FloatArray?,
        x: Double,
        y: Double,
        z: Double,
    ): Double {
        val skewed = (x + y + z) * F3
        val i = floorInt(x + skewed)
        val j = floorInt(y + skewed)
        val k = floorInt(z + skewed)
        val unskew = (i + j + k).toDouble() * G3
        val x0 = x - (i.toDouble() - unskew)
        val y0 = y - (j.toDouble() - unskew)
        val z0 = z - (k.toDouble() - unskew)
        val i1: Int
        val j1: Int
        val k1: Int
        val i2: Int
        val j2: Int
        val k2: Int
        if (x0 >= y0) {
            if (y0 >= z0) {
                i1 = ONE_INT
                j1 = ZERO_INT
                k1 = ZERO_INT
                i2 = ONE_INT
                j2 = ONE_INT
                k2 = ZERO_INT
            } else if (x0 >= z0) {
                i1 = ONE_INT
                j1 = ZERO_INT
                k1 = ZERO_INT
                i2 = ONE_INT
                j2 = ZERO_INT
                k2 = ONE_INT
            } else {
                i1 = ZERO_INT
                j1 = ZERO_INT
                k1 = ONE_INT
                i2 = ONE_INT
                j2 = ZERO_INT
                k2 = ONE_INT
            }
        } else if (y0 < z0) {
            i1 = ZERO_INT
            j1 = ZERO_INT
            k1 = ONE_INT
            i2 = ZERO_INT
            j2 = ONE_INT
            k2 = ONE_INT
        } else if (x0 < z0) {
            i1 = ZERO_INT
            j1 = ONE_INT
            k1 = ZERO_INT
            i2 = ZERO_INT
            j2 = ONE_INT
            k2 = ONE_INT
        } else {
            i1 = ZERO_INT
            j1 = ONE_INT
            k1 = ZERO_INT
            i2 = ONE_INT
            j2 = ONE_INT
            k2 = ZERO_INT
        }
        val x1 = x0 - i1.toDouble() + G3
        val y1 = y0 - j1.toDouble() + G3
        val z1 = z0 - k1.toDouble() + G3
        val x2 = x0 - i2.toDouble() + TWO * G3
        val y2 = y0 - j2.toDouble() + TWO * G3
        val z2 = z0 - k2.toDouble() + TWO * G3
        val x3 = x0 - ONE + THREE * G3
        val y3 = y0 - ONE + THREE * G3
        val z3 = z0 - ONE + THREE * G3
        val ii = wrapIndex(i)
        val jj = wrapIndex(j)
        val kk = wrapIndex(k)
        val gi0 = perm(seed, table, ii + perm(seed, table, jj + perm(seed, table, kk))) % GRADIENT_COUNT
        val gi1 =
            perm(seed, table, ii + i1 + perm(seed, table, jj + j1 + perm(seed, table, kk + k1))) % GRADIENT_COUNT
        val gi2 =
            perm(seed, table, ii + i2 + perm(seed, table, jj + j2 + perm(seed, table, kk + k2))) % GRADIENT_COUNT
        val gi3 =
            perm(seed, table, ii + ONE_INT + perm(seed, table, jj + ONE_INT + perm(seed, table, kk + ONE_INT))) %
                GRADIENT_COUNT
        val sum =
            corner3(gi0, x0, y0, z0) +
                corner3(gi1, x1, y1, z1) +
                corner3(gi2, x2, y2, z2) +
                corner3(gi3, x3, y3, z3)
        return (SCALE_3D * sum).coerceIn(-ONE, ONE)
    }

    private fun corner3(
        gi: Int,
        x: Double,
        y: Double,
        z: Double,
    ): Double {
        var t = KERNEL_3D - x * x - y * y - z * z
        if (t <= ZERO) {
            return ZERO
        }
        t *= t
        return t * t * gradDot(gi, x, y, z)
    }

    private fun floorInt(value: Double): Int {
        val whole = value.toInt()
        return if (whole.toDouble() > value) whole - ONE_INT else whole
    }

    private fun wrapIndex(value: Int): Int {
        val residue = value % PERM_SIZE
        return if (residue < ZERO_INT) residue + PERM_SIZE else residue
    }

    private fun perm(
        seed: Long,
        table: FloatArray?,
        index: Int,
    ): Int {
        val wrapped = wrapIndex(index)
        val hashed = table?.get(wrapped) ?: SeededRandom.hash01(seed, wrapped)
        return (hashed * PERM_SCALE).toInt().coerceIn(ZERO_INT, PERM_SIZE - ONE_INT)
    }

    /**
     * Published 12-direction gradient table (Gustavson) evaluated as
     * a dot product. Pass `z = 0.0` for the 2D projection. The branch
     * indices 0..11 are the table rows, not magic tuning values.
     */
    @Suppress("MagicNumber")
    private fun gradDot(
        index: Int,
        x: Double,
        y: Double,
        z: Double,
    ): Double =
        when (index) {
            0 -> x + y
            1 -> -x + y
            2 -> x - y
            3 -> -x - y
            4 -> x + z
            5 -> -x + z
            6 -> x - z
            7 -> -x - z
            8 -> y + z
            9 -> -y + z
            10 -> y - z
            11 -> -y - z
            else -> ZERO
        }

    private const val ZERO_INT: Int = 0
    private const val ZERO_LONG: Long = 0L
    private const val ONE_INT: Int = 1
    private const val ZERO: Double = 0.0
    private const val ONE: Double = 1.0
    private const val HALF: Double = 0.5
    private const val TWO: Double = 2.0
    private const val THREE: Double = 3.0
    private const val SIX: Double = 6.0
    private const val SCALE_2D: Double = 70.0
    private const val SCALE_3D: Double = 32.0
    private const val KERNEL_2D: Double = 0.5
    private const val KERNEL_3D: Double = 0.6
    private const val PERM_SIZE: Int = 256
    private const val PERM_SCALE: Float = 256f
    private const val GRADIENT_COUNT: Int = 12
    private const val MIN_OCTAVES: Int = 1
    private const val MAX_OCTAVES: Int = 8
    private const val MIN_LACUNARITY: Double = 1.0
    private const val MAX_LACUNARITY: Double = 8.0
    private const val MIN_GAIN: Double = 0.0
    private const val MAX_GAIN: Double = 1.0
    private val F2: Double = HALF * (sqrt(THREE) - ONE)
    private val G2: Double = (THREE - sqrt(THREE)) / SIX
    private const val F3: Double = ONE / THREE
    private const val G3: Double = ONE / SIX
}
