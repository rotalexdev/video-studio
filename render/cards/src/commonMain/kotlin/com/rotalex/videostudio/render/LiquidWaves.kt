package com.rotalex.videostudio.render

import kotlin.math.sin

/**
 * Resolved `bg/liquid-waves` parameters (typed -> legacy -> default,
 * see `CardParamResolvers.resolveLiquidWaves`).
 */
data class LiquidParams(
    val seed: Long,
    val level: Float,
    val layers: Int,
    val speed: Float,
    val amplitude: Float,
)

/**
 * Pure liquid-waves model behind the `bg/liquid-waves` card:
 * layered sine-plus-noise surface waves over a liquid level that
 * rises toward its target with a [Motion] spring. Every value is a
 * closed-form function of (params, layer, phase, x) — no simulation
 * state, no clocks — so any render chunking produces identical
 * frames. At phase 0 the fill already sits at [MIN_VISIBLE_FILL]
 * of the target, so the first frame is composed, never empty.
 *
 * Cost per frame: `layers x POINTS_PER_LAYER` surface samples
 * (one sine plus one `noise2` each), at most 4 x 41 = 164 samples —
 * orders of magnitude inside the interpreter per-chunk budget.
 */
internal object LiquidWaves {
    /** Maximum simultaneous wave layers accepted by `layers`. */
    const val MAX_LAYERS: Int = 4

    /** Default layer count when no parameter is supplied. */
    const val DEFAULT_LAYERS: Int = 3

    /** Default wave seed when no parameter is supplied. */
    const val DEFAULT_SEED: Long = 7L

    /** Minimum `level` (target fill fraction) accepted. */
    const val MIN_LEVEL: Float = 0f

    /** Maximum `level` (target fill fraction) accepted. */
    const val MAX_LEVEL: Float = 1f

    /** Default `level` when no parameter is supplied. */
    const val DEFAULT_LEVEL: Float = 0.62f

    /** Minimum `speed` (wave advance multiplier) accepted. */
    const val MIN_SPEED: Float = 0.1f

    /** Maximum `speed` (wave advance multiplier) accepted. */
    const val MAX_SPEED: Float = 3f

    /** Default `speed` when no parameter is supplied. */
    const val DEFAULT_SPEED: Float = 1f

    /** Minimum `amplitude` (wave height, canvas fraction) accepted. */
    const val MIN_AMPLITUDE: Float = 0f

    /** Maximum `amplitude` (wave height, canvas fraction) accepted. */
    const val MAX_AMPLITUDE: Float = 0.15f

    /** Default `amplitude` when no parameter is supplied. */
    const val DEFAULT_AMPLITUDE: Float = 0.05f

    /** Surface samples per layer path (cost bound, declared). */
    const val POINTS_PER_LAYER: Int = 41

    /** Fill share already visible at phase 0 of the target level. */
    const val MIN_VISIBLE_FILL: Float = 0.22f

    /** Fill reduction per layer index behind the front layer. */
    const val LAYER_FILL_STEP: Float = 0.07f

    /** Amplitude decay per layer index behind the front layer. */
    const val LAYER_AMP_DECAY: Float = 0.18f

    /** Base sine frequency in cycles across the canvas width. */
    const val BASE_FREQ_CYCLES: Float = 1.6f

    /** Extra sine cycles per layer index behind the front. */
    const val FREQ_STEP: Float = 0.5f

    /** Extra wave advance speed per layer index behind the front. */
    const val SPEED_STEP: Float = 0.31f

    /** Full wave-phase turns travelled over the cue at speed 1. */
    const val TIME_TURNS: Float = 1.25f

    /** Noise-space frequency across the canvas width. */
    const val NOISE_FREQ: Float = 2.2f

    /** Noise x offset per layer index. */
    const val NOISE_LAYER_OFFSET: Float = 7.3f

    /** Noise time-axis travel over the cue at speed 1. */
    const val TIME_NOISE_SPEED: Float = 0.9f

    /** Noise time offset per layer index. */
    const val NOISE_TIME_OFFSET: Float = 3.1f

    /** Weight of the sine term in the surface shape. */
    const val SINE_WEIGHT: Float = 0.65f

    /** Weight of the noise term in the surface shape. */
    const val NOISE_WEIGHT: Float = 0.35f

    /** Back-layer fill alpha. */
    const val BACK_ALPHA: Float = 0.16f

    /** Front-layer fill alpha. */
    const val FRONT_ALPHA: Float = 0.52f

    /**
     * Current fill fraction for a target [level] at cue-local
     * [phase]: the level eased by [Motion.springSoft] from
     * [MIN_VISIBLE_FILL] of the target, so frame 0 is already
     * composed and the spring overshoot reads as liquid slosh.
     * Pure function of its inputs.
     */
    fun fillFraction(
        level: Float,
        phase: Float,
    ): Float {
        val clampedLevel = level.coerceIn(MIN_LEVEL, MAX_LEVEL)
        val eased = Motion.springSoft(phase)
        return clampedLevel * (MIN_VISIBLE_FILL + (1f - MIN_VISIBLE_FILL) * eased)
    }

    /**
     * Surface y (unit canvas coordinates, y down) of [layer] at
     * horizontal position [x] and cue-local [phase]. Closed form:
     * per-layer fill base plus sine-plus-noise undulation whose
     * phase advances deterministically with [phase]. Layer 0 is
     * the back layer. Pure function of its inputs.
     */
    fun surfaceY(
        params: LiquidParams,
        layer: Int,
        phase: Float,
        x: Float,
    ): Float {
        val fill = fillFraction(params.level, phase) * (1f - LAYER_FILL_STEP * layer)
        val baseY = 1f - fill
        val amplitude =
            params.amplitude.coerceIn(MIN_AMPLITUDE, MAX_AMPLITUDE) * (1f - LAYER_AMP_DECAY * layer)
        val safeSpeed = params.speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val freq = BASE_FREQ_CYCLES + FREQ_STEP * layer
        val advance = phase * safeSpeed * (1f + SPEED_STEP * layer) * TIME_TURNS
        val seedPhase = SeededRandom.hash01(params.seed, SEED_PHASE_BASE + layer).toDouble() * TWO_PI
        val sine = sin(TWO_PI * (freq * x + advance).toDouble() + seedPhase)
        val noise =
            Noise
                .noise2(
                    params.seed,
                    x * NOISE_FREQ + layer * NOISE_LAYER_OFFSET,
                    phase * safeSpeed * TIME_NOISE_SPEED + layer * NOISE_TIME_OFFSET,
                ).toDouble()
        val wave = SINE_WEIGHT.toDouble() * sine + NOISE_WEIGHT.toDouble() * noise
        return (baseY.toDouble() + amplitude.toDouble() * wave).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Surface polyline of [layer] at [phase] as flattened x/y pairs
     * in unit coordinates: exactly [POINTS_PER_LAYER] samples
     * spanning x 0..1. Pure function of its inputs.
     */
    fun layerPoints(
        params: LiquidParams,
        layer: Int,
        phase: Float,
    ): FloatArray {
        val points = FloatArray(POINTS_PER_LAYER * 2)
        var index = ZERO_INT
        var step = ZERO_INT
        while (step < POINTS_PER_LAYER) {
            val x = step.toFloat() / (POINTS_PER_LAYER - 1).toFloat()
            points[index] = x
            points[index + 1] = surfaceY(params, layer, phase, x)
            index += 2
            step++
        }
        return points
    }

    private const val ZERO_INT: Int = 0
    private const val SEED_PHASE_BASE: Int = 100
    private const val TWO_PI: Double = 6.283185307179586
}
