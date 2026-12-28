package com.rotalex.videostudio.render

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Pattern modes of `bg/generative-pattern`; [wireName] is the typed/legacy parameter value. */
enum class GenerativeMode(
    val wireName: String,
) {
    MOIRE("moire"),
    GRID("grid"),
    HALFTONE("halftone"),
    ;

    companion object {
        /** Mode for a wire value, or null when it is not a known mode. */
        fun fromWire(name: String?): GenerativeMode? = entries.firstOrNull { it.wireName == name }
    }
}

/**
 * Resolved `bg/generative-pattern` parameters (typed -> legacy ->
 * default, see `CardParamResolvers.resolveGenerative`).
 */
data class GenerativeParams(
    val seed: Long,
    val mode: GenerativeMode,
    val density: Int,
    val speed: Float,
    val steps: Int,
)

/**
 * Pure generative-pattern model behind the `bg/generative-pattern`
 * card: moire, grid and halftone marks evaluated at a quantized
 * phase, so the pattern advances in discrete steps and never
 * drifts smoothly. Every mark is a closed-form function of
 * (params, quantized phase, index) — identical inputs give
 * identical marks in any call order, and every phase inside one
 * step renders identical pixels (chunk invariance).
 *
 * Cost per frame is capped by construction: at most [MAX_MARKS]
 * marks total (halftone is the worst case at [MAX_COLUMNS] x
 * [MAX_ROWS]); grid cells and moire line pairs derive from the
 * same `density` parameter and stay under the cap.
 */
internal object GenerativePattern {
    /** Default seed when no parameter is supplied. */
    const val DEFAULT_SEED: Long = 7L

    /** Seed range accepted from any route: 0..[MAX_SEED] (else clamped). */
    const val MAX_SEED: Long = 1000000L

    /** Default mode when no parameter is supplied. */
    val DEFAULT_MODE: GenerativeMode = GenerativeMode.MOIRE

    /** Maximum `density` (marks parameter) accepted. */
    const val MAX_DENSITY: Int = 40

    /** Default `density` when no parameter is supplied. */
    const val DEFAULT_DENSITY: Int = 28

    /** Minimum `speed` (quantized-step advance multiplier) accepted. */
    const val MIN_SPEED: Float = 0.1f

    /** Maximum `speed` (quantized-step advance multiplier) accepted. */
    const val MAX_SPEED: Float = 3f

    /** Default `speed` when no parameter is supplied. */
    const val DEFAULT_SPEED: Float = 1f

    /** Maximum quantization steps per beat accepted by `steps`. */
    const val MAX_STEPS: Int = 24

    /** Default quantization steps per beat (12 fps feel on a typical beat). */
    const val DEFAULT_STEPS: Int = 12

    /** Halftone column cap at max density. */
    const val MAX_COLUMNS: Int = 20

    /** Halftone row cap at max density. */
    const val MAX_ROWS: Int = 20

    /** Total marks cap across modes (halftone worst case). */
    const val MAX_MARKS: Int = MAX_COLUMNS * MAX_ROWS

    /** Moire/grid fill alpha (bounded low contrast behind text). */
    const val LINE_ALPHA: Float = 0.18f

    /** Halftone dot alpha (bounded low contrast behind text). */
    const val DOT_ALPHA: Float = 0.16f

    /** Moire/grid line stroke width in dp. */
    const val LINE_WIDTH_DP: Float = 1.6f

    /** Moire interference scale growth per quantized step. */
    const val MOIRE_STEP_GAIN: Float = 0.06f

    /** Grid cell size at density 1, in canvas fraction. */
    const val GRID_CELL_BASE: Float = 0.5f

    /** Grid rotation per quantized step, degrees. */
    const val GRID_ROTATE_STEP: Float = 2.25f

    /** Halftone dot radius in dp at full modulation. */
    const val DOT_RADIUS_DP: Float = 3.5f

    /** Halftone modulation depth (radius share driven by the field). */
    const val DOT_MODULATION: Float = 0.75f

    /** Halftone field frequency in cycles across the canvas. */
    const val DOT_FREQ: Float = 2.4f

    /** Dot radius floor share of [DOT_RADIUS_DP]. */
    const val DOT_MIN_SHARE: Float = 0.25f

    /**
     * Phase quantized to [steps] discrete steps per beat:
     * `floor(clamp01(phase) * steps) / steps`, with phase 1
     * mapping to the last step (never steps+1). Pure function of
     * its inputs — two phases in the same step quantize equal.
     */
    fun quantizedPhase(
        phase: Float,
        steps: Int,
    ): Float {
        val safeSteps = steps.coerceAtLeast(1)
        val clamped = Anim.clamp01(phase)
        if (clamped >= 1f) return (safeSteps - 1).toFloat() / safeSteps.toFloat()
        val stepped = (clamped * safeSteps.toFloat()).toInt()
        return stepped.toFloat() / safeSteps.toFloat()
    }

    /**
     * Quantized step index advanced by [phase] at [speed]:
     * `floor(quantizedPhase(phase, steps) * steps * speed)`
     * measured in whole steps, so speed scales the jump rate
     * without ever leaving the discrete grid. Pure function.
     */
    fun stepIndex(
        phase: Float,
        steps: Int,
        speed: Float,
    ): Int {
        val safeSteps = steps.coerceAtLeast(1)
        val safeSpeed = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        return (quantizedPhase(phase, safeSteps) * safeSteps.toFloat() * safeSpeed).toInt()
    }

    /**
     * Total marks the pattern draws for ([mode], [density]):
     * halftone `columns * rows`, grid `2 * cells`, moire
     * `2 * pairs`. Pure function of its inputs; the halftone
     * product at max density equals [MAX_MARKS].
     */
    fun markCount(
        mode: GenerativeMode,
        density: Int,
    ): Int {
        val safeDensity = density.coerceIn(ZERO_INT, MAX_DENSITY)
        val (columns, rows) = gridAxes(safeDensity)
        return when (mode) {
            GenerativeMode.MOIRE -> safeDensity * 2
            GenerativeMode.GRID -> columns + 1 + rows + 1
            GenerativeMode.HALFTONE -> columns * rows
        }
    }

    /**
     * Marks of [params] at cue-local [phase] as flattened
     * parameters per mark, always evaluated at the quantized
     * phase: moire/grid return line endpoints (x1, y1, x2, y2 in
     * unit coordinates), halftone returns dot centers plus radius
     * share (x, y, r). Density 0 yields an empty array. Pure
     * function of its inputs.
     */
    fun marks(
        params: GenerativeParams,
        phase: Float,
    ): FloatArray {
        val density = params.density.coerceIn(ZERO_INT, MAX_DENSITY)
        if (density <= ZERO_INT) return FloatArray(ZERO_INT)
        val speed = params.speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val step = stepIndex(phase, params.steps, speed)
        return when (params.mode) {
            GenerativeMode.MOIRE -> moireMarks(params.seed, density, step)
            GenerativeMode.GRID -> gridMarks(density, step)
            GenerativeMode.HALFTONE -> halftoneMarks(params.seed, density, step)
        }
    }

    private fun moireMarks(
        seed: Long,
        density: Int,
        step: Int,
    ): FloatArray {
        val out = FloatArray(density * LINE_COMPONENTS * TWO_INT)
        val jitter = SeededRandom.hash01(seed, CH_JITTER).toDouble()
        val spacingA = MOIRE_SPACING_BASE * (1.0 + MOIRE_STEP_GAIN * step) + jitter * MOIRE_JITTER_SPAN
        val spacingB = spacingA * MOIRE_SPACING_RATIO
        val angleA = MOIRE_BASE_ANGLE + step * MOIRE_ROTATE_STEP
        val angleB = angleA + MOIRE_ANGLE_OFFSET
        var index = ZERO_INT
        var line = ZERO_INT
        while (line < density) {
            val atA = (line + ONE).toDouble() / (density + ONE).toDouble()
            writeOffsetLine(out, index, spacingA, angleA, atA)
            index += LINE_COMPONENTS
            val atB = (line + ONE).toDouble() / (density + ONE).toDouble()
            writeOffsetLine(out, index, spacingB, angleB, atB)
            index += LINE_COMPONENTS
            line++
        }
        return out
    }

    private fun writeOffsetLine(
        out: FloatArray,
        offset: Int,
        spacing: Double,
        angleRad: Double,
        at: Double,
    ) {
        val reach = sqrt(TWO) * HALF
        val dirX = cos(angleRad)
        val dirY = sin(angleRad)
        val shift = (at - HALF) * spacing
        val centerX = HALF - dirY * shift
        val centerY = HALF + dirX * shift
        out[offset] = (centerX - dirX * reach).toFloat()
        out[offset + ONE] = (centerY - dirY * reach).toFloat()
        out[offset + TWO_INT] = (centerX + dirX * reach).toFloat()
        out[offset + THREE_INT] = (centerY + dirY * reach).toFloat()
    }

    private fun gridMarks(
        density: Int,
        step: Int,
    ): FloatArray {
        val (columns, rows) = gridAxes(density)
        val out = FloatArray((columns + rows + TWO_INT) * LINE_COMPONENTS)
        val rotation = step * GRID_ROTATE_STEP * PI / DEGREES_IN_CIRCLE
        val cosR = cos(rotation)
        val sinR = sin(rotation)
        var index = ZERO_INT
        var col = ZERO_INT
        while (col <= columns) {
            val at = col.toFloat() / columns.toFloat()
            writeRotated(out, index, floatArrayOf(at, 0f, at, 1f), cosR, sinR)
            index += LINE_COMPONENTS
            col++
        }
        var row = ZERO_INT
        while (row <= rows) {
            val at = row.toFloat() / rows.toFloat()
            writeRotated(out, index, floatArrayOf(0f, at, 1f, at), cosR, sinR)
            index += LINE_COMPONENTS
            row++
        }
        return out
    }

    private fun writeRotated(
        out: FloatArray,
        offset: Int,
        segment: FloatArray,
        cosR: Double,
        sinR: Double,
    ) {
        val p1x = segment[ZERO_INT].toDouble() - HALF
        val p1y = segment[ONE].toDouble() - HALF
        val p2x = segment[TWO_INT].toDouble() - HALF
        val p2y = segment[THREE_INT].toDouble() - HALF
        out[offset] = (p1x * cosR - p1y * sinR + HALF).toFloat()
        out[offset + ONE] = (p1x * sinR + p1y * cosR + HALF).toFloat()
        out[offset + TWO_INT] = (p2x * cosR - p2y * sinR + HALF).toFloat()
        out[offset + THREE_INT] = (p2x * sinR + p2y * cosR + HALF).toFloat()
    }

    private fun halftoneMarks(
        seed: Long,
        density: Int,
        step: Int,
    ): FloatArray {
        val (columns, rows) = gridAxes(density)
        val out = FloatArray(columns * rows * DOT_COMPONENTS)
        val time = step * TIME_STEP
        var index = ZERO_INT
        var row = ZERO_INT
        while (row < rows) {
            var col = ZERO_INT
            while (col < columns) {
                val u: Float = if (columns <= ONE) HALF.toFloat() else col.toFloat() / (columns - ONE).toFloat()
                val v: Float = if (rows <= ONE) HALF.toFloat() else row.toFloat() / (rows - ONE).toFloat()
                val field =
                    Noise
                        .noise2(seed, (u * DOT_FREQ).toFloat(), (v * DOT_FREQ + time).toFloat())
                        .toDouble()
                val share = DOT_MIN_SHARE + DOT_MODULATION * (HALF + HALF * field)
                val radius = if (field > NEGATIVE_HALF) DOT_RADIUS_DP * share else DOT_RADIUS_DP * DOT_MIN_SHARE
                out[index] = u
                out[index + ONE] = v
                out[index + TWO_INT] = radius.toFloat()
                index += DOT_COMPONENTS
                col++
            }
            row++
        }
        return out
    }

    private fun gridAxes(density: Int): Pair<Int, Int> {
        val columns = (ONE + density).coerceAtMost(MAX_COLUMNS)
        val rows = (TWO_INT + density / TWO_INT).coerceAtMost(MAX_ROWS)
        return columns to rows
    }



    private const val ZERO_INT: Int = 0
    private const val ONE: Int = 1
    private const val TWO_INT: Int = 2
    private const val THREE_INT: Int = 3
    /** Floats per line mark (x1, y1, x2, y2). */
    const val LINE_COMPONENTS: Int = 4

    /** Offset of the second endpoint inside a line mark. */
    const val LINE_END_OFFSET: Int = 2

    /** Floats per halftone dot (x, y, radius). */
    const val DOT_COMPONENTS: Int = 3
    private const val DEGREES_IN_CIRCLE: Double = 180.0
    private const val HALF: Double = 0.5
    private const val TWO: Double = 2.0
    private const val NEGATIVE_HALF: Double = -0.5
    private const val CH_JITTER: Int = 0
    private const val MOIRE_SPACING_BASE: Double = 1.0
    private const val MOIRE_SPACING_RATIO: Double = 1.6
    private const val MOIRE_JITTER_SPAN: Double = 0.12
    private const val MOIRE_BASE_ANGLE: Double = 0.3
    private const val MOIRE_ANGLE_OFFSET: Double = 0.65
    private const val MOIRE_ROTATE_STEP: Double = 0.02
    private const val TIME_STEP: Double = 0.35
}
