package com.rotalex.videostudio.render

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Resolved `bg/flow-field` parameters (typed -> legacy -> default,
 * see `CardParamResolvers.resolveFlowField`).
 */
data class FlowFieldParams(
    val seed: Long,
    val density: Int,
    val scale: Float,
    val speed: Float,
)

/**
 * One particle's trail at one frame: polyline points oldest-first
 * as flattened x/y pairs in unit canvas coordinates (they may drift
 * slightly outside [0, 1]; the canvas clips), the fade-in factor
 * for the first steps of a life, and whether the trail draws in
 * the accent role (otherwise muted).
 */
internal data class FlowTrail(
    val points: FloatArray,
    val fadeIn: Float,
    val useAccent: Boolean,
)

/**
 * Pure flow-field model behind the `bg/flow-field` card: particles
 * advected through a [Noise.noise3] field whose z coordinate
 * advances with the cue. The frame at cue-local `phase` is a pure
 * function of (seed, density, scale, speed, phase): simulation
 * always re-runs from beat start for a fixed step count derived
 * from `phase` (`stepsAt`), so any chunking of the render produces
 * identical frames and no state is carried between frames.
 *
 * Respawns are deterministic life cycles: each particle has a
 * seeded lifetime and phase offset; when a life ends the next one
 * spawns at a fresh seeded position, the trail clips at the
 * boundary and fades in, so nothing pops or streaks.
 *
 * Cost per frame: `density * stepsAt(phase)` noise samples (each
 * `noise3` is 11 hash lookups) plus `density * TRAIL_SEGMENTS`
 * drawn segments. Declared defaults: [DEFAULT_DENSITY] particles,
 * [TOTAL_STEPS] steps, [TRAIL_SEGMENTS] trail segments.
 */
internal object FlowField {
    /** Maximum particle count accepted by the `density` parameter. */
    const val MAX_PARTICLES: Int = 100

    /** Default particle count when no parameter is supplied. */
    const val DEFAULT_DENSITY: Int = 56

    /** Default field seed when no parameter is supplied. */
    const val DEFAULT_SEED: Long = 7L

    /** Minimum `scale` (field frequency multiplier) accepted. */
    const val MIN_SCALE: Float = 0.25f

    /** Maximum `scale` (field frequency multiplier) accepted. */
    const val MAX_SCALE: Float = 4f

    /** Default `scale` when no parameter is supplied. */
    const val DEFAULT_SCALE: Float = 1.6f

    /** Minimum `speed` (step-length multiplier) accepted. */
    const val MIN_SPEED: Float = 0.1f

    /** Maximum `speed` (step-length multiplier) accepted. */
    const val MAX_SPEED: Float = 3f

    /** Default `speed` when no parameter is supplied. */
    const val DEFAULT_SPEED: Float = 1f

    /** Fixed simulation steps spanning a whole cue (phase 0..1). */
    const val TOTAL_STEPS: Int = 40

    /** Drawn trail segments per particle (points = segments + 1). */
    const val TRAIL_SEGMENTS: Int = 12

    /** Shortest particle lifetime, in simulation steps. */
    const val LIFE_MIN_STEPS: Int = 42

    /** Extra lifetime range beyond [LIFE_MIN_STEPS], in steps. */
    const val LIFE_SPAN_STEPS: Int = 54

    /** Unit-canvas distance travelled per step at speed 1. */
    const val STEP_LENGTH: Double = 0.009

    /** Noise-space frequency per unit canvas coordinate at scale 1. */
    const val BASE_FREQ: Double = 2.6

    /** Noise z distance travelled over a whole cue. */
    const val Z_EVOLVE: Double = 1.35

    /** Spawn positions stay this far inside the canvas on each side. */
    const val SPAWN_MARGIN: Double = 0.06

    /** Spawn area width/height inside the margin, in unit coordinates. */
    const val POSITION_SPAN: Double = 0.88

    /** Steps over which a fresh life fades in from 0 to full alpha. */
    const val FADE_IN_STEPS: Float = 8f

    /** Share of particles drawing in the accent role (rest muted). */
    const val ACCENT_SHARE: Float = 0.7f

    /** Trail stroke width in dp. */
    const val STROKE_DP: Float = 2f

    /** Head dot radius in dp. */
    const val HEAD_RADIUS_DP: Float = 2.2f

    /** Alpha of the oldest trail segment at full fade-in. */
    const val TRAIL_ALPHA_MIN: Float = 0.1f

    /** Alpha added from the oldest to the newest trail segment. */
    const val TRAIL_ALPHA_SPAN: Float = 0.45f

    /** Alpha of the head dot at full fade-in. */
    const val HEAD_ALPHA: Float = 0.8f

    /**
     * Fixed simulation step count for a cue-local [phase]:
     * `floor(clamp01(phase) * TOTAL_STEPS)`, with phase 1 mapping
     * to [TOTAL_STEPS]. Pure function of `phase`.
     */
    fun stepsAt(phase: Float): Int {
        val clamped = Anim.clamp01(phase)
        return if (clamped >= 1f) {
            TOTAL_STEPS
        } else {
            (clamped * TOTAL_STEPS).toInt()
        }
    }

    /**
     * Trails of every particle at cue-local [phase], oldest point
     * first per trail. Parameters are clamped to the declared
     * ranges (density 0..[MAX_PARTICLES]); pure function of its
     * inputs — identical inputs give identical trails in any call
     * order, which is what makes render chunking invisible.
     */
    fun trails(
        seed: Long,
        density: Int,
        scale: Float,
        speed: Float,
        phase: Float,
    ): List<FlowTrail> {
        val safeDensity = density.coerceIn(ZERO_INT, MAX_PARTICLES)
        val safeScale = scale.coerceIn(MIN_SCALE, MAX_SCALE).toDouble()
        val safeSpeed = speed.coerceIn(MIN_SPEED, MAX_SPEED).toDouble()
        val step = stepsAt(phase)
        val table = Noise.permTable(seed)
        val result = mutableListOf<FlowTrail>()
        var index = ZERO_INT
        while (index < safeDensity) {
            result += trailOf(seed, table, index, safeScale, safeSpeed, step)
            index++
        }
        return result
    }

    /**
     * Trail of one particle at simulation [step], with scale/speed
     * clamped to the declared ranges. Callers build the permutation
     * table once per frame (`Noise.permTable`) and pass it in; the
     * card evaluates particles one at a time interleaved with
     * drawing.
     */
    @Suppress("LongParameterList")
    fun trailAt(
        seed: Long,
        table: FloatArray,
        index: Int,
        scale: Float,
        speed: Float,
        step: Int,
    ): FlowTrail =
        trailOf(
            seed,
            table,
            index,
            scale.coerceIn(MIN_SCALE, MAX_SCALE).toDouble(),
            speed.coerceIn(MIN_SPEED, MAX_SPEED).toDouble(),
            step,
        )

    @Suppress("LongParameterList")
    private fun trailOf(
        seed: Long,
        table: FloatArray,
        index: Int,
        scale: Double,
        speed: Double,
        step: Int,
    ): FlowTrail {
        val base = index * PARTICLE_HASH_STRIDE
        val lifeSpan =
            LIFE_MIN_STEPS +
                (SeededRandom.hash01(seed, base + CH_LIFE_SPAN).toDouble() * LIFE_SPAN_STEPS).toInt()
        val offset = (SeededRandom.hash01(seed, base + CH_OFFSET).toDouble() * lifeSpan).toInt()
        val total = step + offset
        val cycle = total / lifeSpan
        val age = total % lifeSpan
        val spawnBase = base + CH_SPAWN_BASE + cycle * 2
        var x = SPAWN_MARGIN + POSITION_SPAN * SeededRandom.hash01(seed, spawnBase).toDouble()
        var y = SPAWN_MARGIN + POSITION_SPAN * SeededRandom.hash01(seed, spawnBase + 1).toDouble()
        val pointCount = if (age <= TRAIL_SEGMENTS) age + 1 else TRAIL_SEGMENTS + 1
        val points = FloatArray(pointCount * 2)
        var pointIndex = ZERO_INT
        if (age <= TRAIL_SEGMENTS) {
            points[pointIndex] = x.toFloat()
            points[pointIndex + 1] = y.toFloat()
            pointIndex += 2
        }
        val freqScale = scale * BASE_FREQ
        val zStep = Z_EVOLVE / TOTAL_STEPS.toDouble()
        var z = (step - age).toDouble() * zStep
        var t = ZERO_INT
        while (t < age) {
            val field =
                Noise
                    .noise3(
                        table,
                        (x * freqScale).toFloat(),
                        (y * freqScale).toFloat(),
                        z.toFloat(),
                    ).toDouble()
            val angle = field * PI
            val length = STEP_LENGTH * speed
            x += cos(angle) * length
            y += sin(angle) * length
            if (t + 1 >= age - TRAIL_SEGMENTS) {
                points[pointIndex] = x.toFloat()
                points[pointIndex + 1] = y.toFloat()
                pointIndex += 2
            }
            z += zStep
            t++
        }
        val fadeIn = ((age + 1).toFloat() / FADE_IN_STEPS).coerceAtMost(1f)
        val useAccent = SeededRandom.hash01(seed, base + CH_ACCENT) < ACCENT_SHARE
        return FlowTrail(points = points, fadeIn = fadeIn, useAccent = useAccent)
    }

    private const val ZERO_INT: Int = 0
    private const val PARTICLE_HASH_STRIDE: Int = 32
    private const val CH_SPAWN_BASE: Int = 8
    private const val CH_LIFE_SPAN: Int = 2
    private const val CH_OFFSET: Int = 3
    private const val CH_ACCENT: Int = 4
}
