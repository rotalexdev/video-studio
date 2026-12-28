package com.rotalex.videostudio.render

import kotlin.math.sin

/**
 * Resolved `bg/parallax-motes` parameters (typed -> legacy ->
 * default, see `CardParamResolvers.resolveParallaxMotes`).
 */
data class ParallaxParams(
    val seed: Long,
    val layers: Int,
    val motes: Int,
    val drift: Float,
    val speed: Float,
)

/**
 * One ambient mote at one frame: position in unit canvas
 * coordinates, edge-faded alpha, and radius in dp.
 */
internal data class Mote(
    val x: Float,
    val y: Float,
    val alpha: Float,
    val radiusDp: Float,
)

/**
 * Pure parallax-motes model behind the `bg/parallax-motes` card:
 * ridge silhouette layers whose surfaces drift at per-layer
 * speeds, plus ambient motes that slowly rise and sway. Depth
 * without 3D: every offset is a closed-form function of
 * (params, layer/index, phase, x) — motes wrap through a
 * fractional cycle with edge fading (no popping), layer drift
 * shifts the sampling coordinates (no accumulated state), so
 * any render chunking produces identical frames and frame 0 is
 * already composed.
 *
 * Cost per frame: `layers x POINTS_PER_LAYER` surface samples
 * (one sine plus one `noise2` each) plus `motes` mote positions
 * (hash lookups only, hard-capped at [MAX_MOTES]). At max params
 * that is 4 x 41 samples and 100 motes — well inside the
 * interpreter per-chunk budget the flow-field cap was set by.
 */
internal object ParallaxMotes {
    /** Maximum silhouette layers accepted by `layers`. */
    const val MAX_LAYERS: Int = 4

    /** Default layer count when no parameter is supplied. */
    const val DEFAULT_LAYERS: Int = 3

    /** Maximum mote count accepted by `motes` (watchdog discipline). */
    const val MAX_MOTES: Int = 100

    /** Default mote count when no parameter is supplied. */
    const val DEFAULT_MOTES: Int = 40

    /** Default field seed when no parameter is supplied. */
    const val DEFAULT_SEED: Long = 7L

    /** Minimum `drift` (parallax travel multiplier) accepted. */
    const val MIN_DRIFT: Float = 0f

    /** Maximum `drift` (parallax travel multiplier) accepted. */
    const val MAX_DRIFT: Float = 2f

    /** Default `drift` when no parameter is supplied. */
    const val DEFAULT_DRIFT: Float = 1f

    /** Minimum `speed` (motion multiplier) accepted. */
    const val MIN_SPEED: Float = 0.1f

    /** Maximum `speed` (motion multiplier) accepted. */
    const val MAX_SPEED: Float = 3f

    /** Default `speed` when no parameter is supplied. */
    const val DEFAULT_SPEED: Float = 1f

    /** Surface samples per layer path (cost bound, declared). */
    const val POINTS_PER_LAYER: Int = 41

    /** Back-layer surface height (unit y) before per-layer steps. */
    const val LAYER_BASE_Y0: Float = 0.34f

    /** Surface height step per layer index (front sits lower). */
    const val LAYER_BASE_STEP: Float = 0.14f

    /** Back-layer ridge amplitude in canvas fraction. */
    const val AMP_BASE: Float = 0.085f

    /** Amplitude decay per layer index. */
    const val AMP_STEP: Float = 0.012f

    /** Base ridge frequency in cycles across the canvas width. */
    const val FREQ_BASE: Float = 1.3f

    /** Extra ridge cycles per layer index. */
    const val FREQ_STEP: Float = 0.45f

    /** Drift travel in canvas widths per cue, per layer index step. */
    const val DRIFT_PER_LAYER: Float = 0.06f

    /** Noise-space frequency across the canvas width. */
    const val NOISE_FREQ: Float = 2.2f

    /** Noise offset per layer index. */
    const val NOISE_LAYER_OFFSET: Float = 7.3f

    /** Noise time-axis travel over the cue at speed 1. */
    const val NOISE_TIME_DRIFT: Float = 0.05f

    /** Weight of the sine term in the ridge shape. */
    const val SINE_WEIGHT: Float = 0.55f

    /** Weight of the noise term in the ridge shape. */
    const val NOISE_WEIGHT: Float = 0.45f

    /** Back-layer gradient top alpha. */
    const val BACK_ALPHA: Float = 0.16f

    /** Front-layer gradient top alpha. */
    const val FRONT_ALPHA: Float = 0.52f

    /** Slowest mote rise rate, canvas heights per cue at speed 1. */
    const val RISE_MIN: Double = 0.03

    /** Extra rise-rate range beyond [RISE_MIN]. */
    const val RISE_SPAN: Double = 0.1

    /** Minimum mote sway amplitude in canvas width. */
    const val SWAY_AMP_MIN: Double = 0.01

    /** Extra sway-amplitude range beyond [SWAY_AMP_MIN]. */
    const val SWAY_AMP_SPAN: Double = 0.05

    /** Minimum mote sway frequency in cycles per cue. */
    const val SWAY_FREQ_MIN: Double = 0.7

    /** Extra sway-frequency range beyond [SWAY_FREQ_MIN]. */
    const val SWAY_FREQ_SPAN: Double = 0.8

    /** Minimum mote radius in dp. */
    const val RADIUS_MIN_DP: Float = 1.2f

    /** Extra mote-radius range beyond [RADIUS_MIN_DP], in dp. */
    const val RADIUS_SPAN_DP: Float = 2.6f

    /** Minimum mote base alpha before edge fading. */
    const val ALPHA_MIN: Double = 0.25

    /** Extra mote base-alpha range beyond [ALPHA_MIN]. */
    const val ALPHA_SPAN: Double = 0.55

    /** Edge distance over which motes fade in/out at wrap. */
    const val EDGE_FADE: Double = 0.12

    /**
     * Ridge surface y (unit canvas coordinates, y down) of
     * [layer] at horizontal position [x] and cue-local [phase].
     * Closed form: the layer's sine/noise shape sampled at
     * x shifted by its deterministic drift, so layers slide at
     * different speeds without accumulated state and wrap
     * seamlessly. Pure function of its inputs.
     */
    fun layerSurfaceY(
        params: ParallaxParams,
        layer: Int,
        phase: Float,
        x: Float,
    ): Float {
        val safeSpeed = params.speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val safeDrift = params.drift.coerceIn(MIN_DRIFT, MAX_DRIFT)
        val baseY = LAYER_BASE_Y0 + LAYER_BASE_STEP * layer
        val amp = AMP_BASE - AMP_STEP * layer
        val freq = FREQ_BASE + FREQ_STEP * layer
        val offset = phase * safeSpeed * safeDrift * DRIFT_PER_LAYER * (layer + 1)
        val seedPhase = SeededRandom.hash01(params.seed, SEED_PHASE_BASE + layer).toDouble() * TWO_PI
        val sine = sin(TWO_PI * freq * (x + offset) + seedPhase)
        val noise =
            Noise
                .noise2(
                    params.seed,
                    (x + offset) * NOISE_FREQ + layer * NOISE_LAYER_OFFSET,
                    layer * NOISE_LAYER_OFFSET + phase * safeSpeed * NOISE_TIME_DRIFT,
                ).toDouble()
        val wave = SINE_WEIGHT.toDouble() * sine + NOISE_WEIGHT.toDouble() * noise
        return (baseY.toDouble() + amp.toDouble() * wave).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Surface polyline of [layer] at [phase] as flattened x/y
     * pairs in unit coordinates: exactly [POINTS_PER_LAYER]
     * samples spanning x 0..1. Pure function of its inputs.
     */
    fun layerPoints(
        params: ParallaxParams,
        layer: Int,
        phase: Float,
    ): FloatArray {
        val points = FloatArray(POINTS_PER_LAYER * 2)
        var index = ZERO_INT
        var step = ZERO_INT
        while (step < POINTS_PER_LAYER) {
            val x = step.toFloat() / (POINTS_PER_LAYER - 1).toFloat()
            points[index] = x
            points[index + 1] = layerSurfaceY(params, layer, phase, x)
            index += 2
            step++
        }
        return points
    }

    /**
     * Every mote at cue-local [phase], in index order. Motes are
     * clamped to 0..[MAX_MOTES]; pure function of its inputs.
     */
    fun motes(
        params: ParallaxParams,
        phase: Float,
    ): List<Mote> {
        val count = params.motes.coerceIn(ZERO_INT, MAX_MOTES)
        val result = mutableListOf<Mote>()
        var index = ZERO_INT
        while (index < count) {
            result += moteAt(params, index, phase)
            index++
        }
        return result
    }

    /**
     * Mote [index] at cue-local [phase]: seeded base position,
     * slow deterministic rise wrapped through the unit cycle,
     * sinusoidal sway, and alpha faded near every wrap edge so
     * respawns never pop. Pure function of its inputs.
     */
    fun moteAt(
        params: ParallaxParams,
        index: Int,
        phase: Float,
    ): Mote {
        val safeSpeed = params.speed.coerceIn(MIN_SPEED, MAX_SPEED).toDouble()
        val base = index * HASH_STRIDE
        val x0 = SeededRandom.hash01(params.seed, base + CH_X).toDouble()
        val y0 = SeededRandom.hash01(params.seed, base + CH_Y).toDouble()
        val rise = RISE_MIN + RISE_SPAN * SeededRandom.hash01(params.seed, base + CH_RISE).toDouble()
        val swayPhase = SeededRandom.hash01(params.seed, base + CH_SWAY_PHASE).toDouble() * TWO_PI
        val swayAmp =
            SWAY_AMP_MIN + SWAY_AMP_SPAN * SeededRandom.hash01(params.seed, base + CH_SWAY_AMP).toDouble()
        val swayFreq =
            SWAY_FREQ_MIN + SWAY_FREQ_SPAN * SeededRandom.hash01(params.seed, base + CH_SWAY_FREQ).toDouble()
        val radiusDp =
            RADIUS_MIN_DP + RADIUS_SPAN_DP * SeededRandom.hash01(params.seed, base + CH_RADIUS)
        val alphaBase = ALPHA_MIN + ALPHA_SPAN * SeededRandom.hash01(params.seed, base + CH_ALPHA).toDouble()
        val y = fract01(y0 - phase.toDouble() * safeSpeed * rise)
        val sway = sin(TWO_PI * (phase.toDouble() * safeSpeed * swayFreq) + swayPhase) * swayAmp
        val x = fract01(x0 + sway)
        val fade = minOf(edgeFade(x), edgeFade(y))
        return Mote(
            x = x.toFloat(),
            y = y.toFloat(),
            alpha = (alphaBase * fade).toFloat(),
            radiusDp = radiusDp,
        )
    }

    private fun fract01(value: Double): Double {
        val whole = value.toInt()
        val fraction = value - whole.toDouble()
        return if (fraction < ZERO) fraction + ONE else fraction
    }

    private fun edgeFade(value: Double): Double {
        val distance = minOf(value, ONE - value)
        return (distance / EDGE_FADE).coerceIn(ZERO, ONE)
    }

    private const val ZERO_INT: Int = 0
    private const val ZERO: Double = 0.0
    private const val ONE: Double = 1.0
    private const val TWO_PI: Double = 6.283185307179586
    private const val HASH_STRIDE: Int = 32
    private const val SEED_PHASE_BASE: Int = 100
    private const val CH_X: Int = 0
    private const val CH_Y: Int = 1
    private const val CH_RISE: Int = 2
    private const val CH_SWAY_PHASE: Int = 3
    private const val CH_SWAY_AMP: Int = 4
    private const val CH_RADIUS: Int = 5
    private const val CH_ALPHA: Int = 6
    private const val CH_SWAY_FREQ: Int = 7
}
