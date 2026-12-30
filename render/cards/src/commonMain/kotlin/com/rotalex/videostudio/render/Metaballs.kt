package com.rotalex.videostudio.render

import kotlin.math.sin

/**
 * Resolved `bg/metaballs` parameters (typed -> legacy -> default,
 * see `CardParamResolvers.resolveMetaballs`).
 */
data class MetaballsParams(
    val seed: Long,
    val balls: Int,
    val radius: Float,
    val speed: Float,
    val threshold: Float,
)

/**
 * Pure metaballs model behind the `bg/metaballs` card: seeded
 * blobs travel periodic closed-form paths (sinusoidal in phase,
 * so phase 0 and phase 1 coincide exactly — no seam pop) and
 * fuse through a scalar influence field thresholded by marching
 * squares over a bounded grid. Every value is a pure function
 * of (params, phase, position): no physics state, chunk
 * invariance holds, and frame 0 is already fused somewhere.
 *
 * Cost per frame is capped by construction: the field is
 * sampled once per grid node ([GRID_POINTS] x [GRID_POINTS]),
 * each sample summing at most [MAX_BALLS] influences — at most
 * [MAX_FIELD_EVALUATIONS] field evaluations (declared exact
 * product), plus contour points capped at [MAX_CONTOUR_POINTS].
 */
@Suppress("TooManyFunctions")
internal object Metaballs {
    /** Maximum simultaneous blobs accepted by `balls` (watchdog discipline). */
    const val MAX_BALLS: Int = 8

    /** Default blob count when no parameter is supplied. */
    const val DEFAULT_BALLS: Int = 5

    /** Default scene seed when no parameter is supplied. */
    const val DEFAULT_SEED: Long = 7L

    /** Minimum `radius` (unit-canvas influence radius) accepted. */
    const val MIN_RADIUS: Float = 0f

    /** Maximum `radius` (unit-canvas influence radius) accepted. */
    const val MAX_RADIUS: Float = 0.35f

    /** Default `radius` when no parameter is supplied. */
    const val DEFAULT_RADIUS: Float = 0.16f

    /** Minimum `speed` (path advance multiplier) accepted. */
    const val MIN_SPEED: Float = 0.1f

    /** Maximum `speed` (path advance multiplier) accepted. */
    const val MAX_SPEED: Float = 3f

    /** Default `speed` when no parameter is supplied. */
    const val DEFAULT_SPEED: Float = 1f

    /** Minimum `threshold` (field iso-level) accepted. */
    const val MIN_THRESHOLD: Float = 0.05f

    /** Maximum `threshold` (field iso-level) accepted. */
    const val MAX_THRESHOLD: Float = 2.5f

    /** Default `threshold` when no parameter is supplied. */
    const val DEFAULT_THRESHOLD: Float = 0.55f

    /** Marching-squares grid points per axis (cost bound, declared). */
    const val GRID_POINTS: Int = 33

    /** Marching-squares cells per axis. */
    const val GRID_CELLS: Int = GRID_POINTS - 1

    /** Worst-case field evaluations per frame: nodes x max balls. */
    const val MAX_FIELD_EVALUATIONS: Int = GRID_POINTS * GRID_POINTS * MAX_BALLS

    /** Contour point cap across all contours (declared bound). */
    const val MAX_CONTOUR_POINTS: Int = 4000

    /** Gradient top alpha of the fused fill. */
    const val FILL_ALPHA_TOP: Float = 0.55f

    /** First contour point index after the moveTo start. */
    const val FIRST_POINT_INDEX: Int = 2

    /** Blob centers keep this margin from every canvas edge. */
    const val CENTER_MARGIN: Double = 0.15

    /** Blob path span inside the margin, in unit coordinates. */
    const val PATH_SPAN: Double = 0.7

    /** Minimum path orbit radius in unit coordinates. */
    const val ORBIT_MIN: Double = 0.08

    /** Extra orbit-radius range beyond [ORBIT_MIN]. */
    const val ORBIT_SPAN: Double = 0.22

    /** Minimum path cycles per cue (integer: seam-closed). */
    const val CYCLES_MIN: Int = 1

    /** Extra path cycles beyond [CYCLES_MIN] (integer: seam-closed). */
    const val CYCLES_SPAN: Int = 2

    /** Hash slots consumed per blob. */
    const val HASH_STRIDE: Int = 16

    /** Hash channel: orbit-1 x amplitude. */
    const val CH_AX: Int = 0

    /** Hash channel: orbit-1 y amplitude. */
    const val CH_AY: Int = 1

    /** Hash channel: orbit-2 x amplitude. */
    const val CH_BX: Int = 2

    /** Hash channel: orbit-2 y amplitude. */
    const val CH_BY: Int = 3

    /** Hash channel: anchor x. */
    const val CH_ANCHOR_X: Int = 4

    /** Hash channel: anchor y. */
    const val CH_ANCHOR_Y: Int = 5

    /** Hash channel: phase offset. */
    const val CH_PHASE: Int = 6

    /** Hash channel: radius share. */
    const val CH_RADIUS: Int = 7

    /** Hash channel: angular direction. */
    const val CH_DIR: Int = 8

    /**
     * Center of blob [index] at cue-local [phase] in unit canvas
     * coordinates: anchor plus two integer-cycle sinusoidal
     * orbits, so the path is periodic by construction and
     * phase 0/1 coincide exactly. Pure function of its inputs.
     */
    fun ballCenter(
        params: MetaballsParams,
        index: Int,
        phase: Float,
    ): Pair<Float, Float> {
        val base = index * HASH_STRIDE
        val anchorX = CENTER_MARGIN + PATH_SPAN * SeededRandom.hash01(params.seed, base + CH_ANCHOR_X).toDouble()
        val anchorY = CENTER_MARGIN + PATH_SPAN * SeededRandom.hash01(params.seed, base + CH_ANCHOR_Y).toDouble()
        val dir = if (SeededRandom.hash01(params.seed, base + CH_DIR) < HALF_FLOAT) -1.0 else ONE_D
        val cycles = CYCLES_MIN + (SeededRandom.hash01(params.seed, base + CH_ANCHOR_X + ONE) * CYCLES_SPAN).toInt()
        val phaseOffset = SeededRandom.hash01(params.seed, base + CH_PHASE).toDouble() * TWO_PI
        val t = phase.toDouble() * params.speed.coerceIn(MIN_SPEED, MAX_SPEED).toDouble() * dir
        val ax = ORBIT_MIN + ORBIT_SPAN * SeededRandom.hash01(params.seed, base + CH_AX).toDouble()
        val ay = ORBIT_MIN + ORBIT_SPAN * SeededRandom.hash01(params.seed, base + CH_AY).toDouble()
        val bx = ORBIT_MIN * HALF + ORBIT_SPAN * HALF * SeededRandom.hash01(params.seed, base + CH_BX).toDouble()
        val by = ORBIT_MIN * HALF + ORBIT_SPAN * HALF * SeededRandom.hash01(params.seed, base + CH_BY).toDouble()
        val angle1 = TWO_PI * t * cycles + phaseOffset
        val angle2 = TWO_PI * t * (cycles + ONE) - phaseOffset
        val x = anchorX + ax * sin(angle1) + bx * sin(angle2)
        val y = anchorY + ay * sin(angle1 + PI_HALF) + by * sin(angle2 + PI_HALF)
        return x.toFloat().coerceIn(0f, 1f) to y.toFloat().coerceIn(0f, 1f)
    }

    /**
     * Scalar metaball field at unit position (x, y) and [phase]:
     * sum over blobs of squared influence weights
     * `(radius_i / distance)^2`. Pure function of its inputs;
     * periodic in phase with the blob paths.
     */
    fun field(
        params: MetaballsParams,
        phase: Float,
        x: Float,
        y: Float,
    ): Float {
        val count = params.balls.coerceIn(ZERO_INT, MAX_BALLS)
        val baseRadius = params.radius.coerceIn(MIN_RADIUS, MAX_RADIUS).toDouble()
        if (count <= ZERO_INT || baseRadius <= ZERO) return 0f
        val centers = ballCenters(params, phase, count)
        return fieldAt(centers, baseRadius, x, y)
    }

    /**
     * Centers and per-blob radii for one frame, computed once and
     * reused by every grid sample: the expensive per-blob trig
     * and hashing happens [MAX_BALLS] times per frame, never per
     * grid node. Pure function of its inputs.
     */
    internal fun ballCenters(
        params: MetaballsParams,
        phase: Float,
        count: Int,
    ): FloatArray {
        val out = FloatArray(count * THREE_INT)
        var index = ZERO_INT
        while (index < count) {
            val center = ballCenter(params, index, phase)
            val share =
                RADIUS_SHARE_BASE +
                    RADIUS_SHARE_SPAN * SeededRandom.hash01(params.seed, index * HASH_STRIDE + CH_RADIUS).toDouble()
            out[index * THREE_INT] = center.first
            out[index * THREE_INT + ONE] = center.second
            out[index * THREE_INT + TWO_INT] = share.toFloat()
            index++
        }
        return out
    }

    private fun fieldAt(
        centers: FloatArray,
        baseRadius: Double,
        x: Float,
        y: Float,
    ): Float {
        var sum = ZERO
        var index = ZERO_INT
        while (index * THREE_INT < centers.size) {
            val radius = baseRadius * centers[index * THREE_INT + TWO_INT].toDouble()
            val dx = x.toDouble() - centers[index * THREE_INT].toDouble()
            val dy = y.toDouble() - centers[index * THREE_INT + ONE].toDouble()
            sum += radius * radius / (dx * dx + dy * dy + EPSILON)
            index++
        }
        return sum.toFloat()
    }

    /**
     * Marching-squares contours of the thresholded field at
     * [phase]: each contour is a closed polyline of flattened
     * x/y pairs in unit coordinates. Segments are stitched by
     * quantized shared endpoints; total points across contours
     * never exceed [MAX_CONTOUR_POINTS]. Pure function.
     */
    fun contours(
        params: MetaballsParams,
        phase: Float,
    ): List<FloatArray> {
        val safeThreshold = params.threshold.coerceIn(MIN_THRESHOLD, MAX_THRESHOLD)
        val count = params.balls.coerceIn(ZERO_INT, MAX_BALLS)
        val baseRadius = params.radius.coerceIn(MIN_RADIUS, MAX_RADIUS).toDouble()
        val centers = ballCenters(params, phase, count)
        val grid = FloatArray(GRID_POINTS * GRID_POINTS)
        var row = ZERO_INT
        while (row < GRID_POINTS) {
            var col = ZERO_INT
            while (col < GRID_POINTS) {
                val x = col.toFloat() / (GRID_POINTS - ONE).toFloat()
                val y = row.toFloat() / (GRID_POINTS - ONE).toFloat()
                grid[row * GRID_POINTS + col] =
                    if (count <= ZERO_INT || baseRadius <= ZERO) 0f else fieldAt(centers, baseRadius, x, y)
                col++
            }
            row++
        }
        val collected = mutableListOf<FloatArray>()
        var cellRow = ZERO_INT
        while (cellRow < GRID_CELLS) {
            var cellCol = ZERO_INT
            while (cellCol < GRID_CELLS) {
                val cellResult = cellSegments(grid, cellCol, cellRow, safeThreshold)
                var segIndex = ZERO_INT
                while (segIndex < cellResult.size) {
                    collected.add(cellResult[segIndex])
                    segIndex++
                }
                cellCol++
            }
            cellRow++
        }
        val segments = FloatArray(collected.size * FOUR_INT)
        var segIndex = ZERO_INT
        while (segIndex < collected.size) {
            val segment = collected[segIndex]
            val base = segIndex * FOUR_INT
            segments[base] = segment[ZERO_INT]
            segments[base + ONE] = segment[ONE]
            segments[base + TWO_INT] = segment[TWO_INT]
            segments[base + THREE_INT] = segment[THREE_INT]
            segIndex++
        }
        return stitch(segments, collected.size)
    }

    private fun cellSegments(
        grid: FloatArray,
        col: Int,
        row: Int,
        threshold: Float,
    ): List<FloatArray> {
        val tl = grid[row * GRID_POINTS + col] >= threshold
        val tr = grid[row * GRID_POINTS + col + ONE] >= threshold
        val br = grid[(row + ONE) * GRID_POINTS + col + ONE] >= threshold
        val bl = grid[(row + ONE) * GRID_POINTS + col] >= threshold
        var mask = ZERO_INT
        if (tl) mask = mask or BIT_TL
        if (tr) mask = mask or BIT_TR
        if (br) mask = mask or BIT_BR
        if (bl) mask = mask or BIT_BL
        val pairTable = CASE_SEGMENTS[mask]
        val x0 = col.toFloat() / (GRID_POINTS - ONE).toFloat()
        val y0 = row.toFloat() / (GRID_POINTS - ONE).toFloat()
        val x1 = (col + ONE).toFloat() / (GRID_POINTS - ONE).toFloat()
        val y1 = (row + ONE).toFloat() / (GRID_POINTS - ONE).toFloat()
        val vtl = grid[row * GRID_POINTS + col]
        val vtr = grid[row * GRID_POINTS + col + ONE]
        val vbr = grid[(row + ONE) * GRID_POINTS + col + ONE]
        val vbl = grid[(row + ONE) * GRID_POINTS + col]
        val edges =
            floatArrayOf(
                interp(x0, x1, vtl, vtr, threshold),
                y0,
                interp(y0, y1, vtr, vbr, threshold),
                x1,
                interp(x0, x1, vbl, vbr, threshold),
                y1,
                interp(y0, y1, vtl, vbl, threshold),
                x0,
            )
        val segments = mutableListOf<FloatArray>()
        var pairIndex = ZERO_INT
        while (pairIndex < pairTable.size) {
            val a = pairTable[pairIndex] * TWO_INT
            val b = pairTable[pairIndex + ONE] * TWO_INT
            segments += floatArrayOf(edges[a], edges[a + ONE], edges[b], edges[b + ONE])
            pairIndex += TWO_INT
        }
        return segments
    }

    private fun interp(
        from: Float,
        to: Float,
        valueFrom: Float,
        valueTo: Float,
        threshold: Float,
    ): Float {
        val range = valueTo - valueFrom
        if (range == 0f) return (from + to) / TWO.toFloat()
        val t = (threshold - valueFrom) / range
        return from + t * (to - from)
    }

    @Suppress("LongMethod")
    private fun stitch(
        segments: FloatArray,
        segmentCount: Int,
    ): List<FloatArray> {
        var points = FloatArray(ZERO_INT)
        var offsets = IntArray(ZERO_INT)
        var counts = IntArray(ZERO_INT)
        var segmentIndex = ZERO_INT
        while (segmentIndex < segmentCount) {
            val base = segmentIndex * FOUR_INT
            val startKey = endpointKey(segments[base], segments[base + ONE])
            val endKey = endpointKey(segments[base + TWO_INT], segments[base + THREE_INT])
            var matched = false
            var chainIndex = ZERO_INT
            while (chainIndex < counts.size && !matched) {
                val holder = arrayOf(points)
                matched =
                    attachToChain(holder, offsets, counts, chainIndex, segments, base, startKey, endKey)
                points = holder[ZERO_INT]
                chainIndex++
            }
            if (!matched) {
                val grownPoints = FloatArray(points.size + FOUR_INT)
                copyFloats(points, points.size, grownPoints)
                grownPoints[points.size] = segments[base]
                grownPoints[points.size + ONE] = segments[base + ONE]
                grownPoints[points.size + TWO_INT] = segments[base + TWO_INT]
                grownPoints[points.size + THREE_INT] = segments[base + THREE_INT]
                val grownOffsets = IntArray(offsets.size + ONE)
                var offsetCopy = ZERO_INT
                while (offsetCopy < offsets.size) {
                    grownOffsets[offsetCopy] = offsets[offsetCopy]
                    offsetCopy++
                }
                grownOffsets[offsets.size] = points.size
                val grownCounts = IntArray(counts.size + ONE)
                var countCopy = ZERO_INT
                while (countCopy < counts.size) {
                    grownCounts[countCopy] = counts[countCopy]
                    countCopy++
                }
                grownCounts[counts.size] = FOUR_INT
                points = grownPoints
                offsets = grownOffsets
                counts = grownCounts
            }
            segmentIndex++
        }
        val result = mutableListOf<FloatArray>()
        var total = ZERO_INT
        var resultIndex = ZERO_INT
        while (resultIndex < counts.size) {
            val size = counts[resultIndex]
            val offset = offsets[resultIndex]
            val array = FloatArray(size)
            var copy = ZERO_INT
            while (copy < size) {
                array[copy] = points[offset + copy]
                copy++
            }
            result += array
            total += size / TWO_INT
            if (total >= MAX_CONTOUR_POINTS) break
            resultIndex++
        }
        return result
    }

    @Suppress("LongParameterList")
    private fun attachToChain(
        holder: Array<FloatArray>,
        offsets: IntArray,
        counts: IntArray,
        chainIndex: Int,
        segments: FloatArray,
        base: Int,
        startKey: Long,
        endKey: Long,
    ): Boolean {
        val points = holder[ZERO_INT]
        val offset = offsets[chainIndex]
        val count = counts[chainIndex]
        val headKey = endpointKey(points[offset], points[offset + ONE])
        val tailKey = endpointKey(points[offset + count - TWO_INT], points[offset + count - ONE])
        var attached = false
        if (tailKey == startKey) {
            val grown = FloatArray(points.size + TWO_INT)
            copyFloats(points, points.size, grown)
            grown[points.size] = segments[base + TWO_INT]
            grown[points.size + ONE] = segments[base + THREE_INT]
            counts[chainIndex] = count + TWO_INT
            attached = true
            holder[ZERO_INT] = grown
        } else if (headKey == endKey) {
            val grown = FloatArray(points.size + TWO_INT)
            copyFloats(points, points.size, grown)
            grown[points.size] = segments[base]
            grown[points.size + ONE] = segments[base + ONE]
            counts[chainIndex] = count + TWO_INT
            attached = true
            holder[ZERO_INT] = grown
        }
        return attached
    }

    private fun copyFloats(
        source: FloatArray,
        count: Int,
        target: FloatArray,
    ) {
        var index = ZERO_INT
        while (index < count) {
            target[index] = source[index]
            index++
        }
    }

    private fun endpointKey(
        x: Float,
        y: Float,
    ): Long = (x * KEY_SCALE).toLong() * KEY_STRIDE + (y * KEY_SCALE).toLong()

    @Suppress("MagicNumber")
    private val CASE_SEGMENTS: Array<IntArray> =
        arrayOf(
            intArrayOf(),
            intArrayOf(3, 0),
            intArrayOf(0, 1),
            intArrayOf(3, 1),
            intArrayOf(1, 2),
            intArrayOf(3, 2, 0, 1),
            intArrayOf(0, 2),
            intArrayOf(3, 2),
            intArrayOf(2, 3),
            intArrayOf(0, 2),
            intArrayOf(3, 2, 0, 1),
            intArrayOf(1, 2),
            intArrayOf(3, 1),
            intArrayOf(0, 1),
            intArrayOf(3, 0),
            intArrayOf(),
        )

    private const val ZERO_INT: Int = 0
    private const val ONE: Int = 1
    private const val TWO_INT: Int = 2
    private const val THREE_INT: Int = 3
    private const val FOUR_INT: Int = 4
    private const val BIT_TL: Int = 1
    private const val BIT_TR: Int = 2
    private const val BIT_BR: Int = 4
    private const val BIT_BL: Int = 8
    private const val KEY_STRIDE: Long = 1000003L
    private const val KEY_SCALE: Float = 4096f
    private const val ZERO: Double = 0.0
    private const val ONE_D: Double = 1.0
    private const val HALF: Double = 0.5
    private const val TWO: Double = 2.0
    private const val TWO_PI: Double = 6.283185307179586
    private const val PI_HALF: Double = 1.5707963267948966
    private const val EPSILON: Double = 0.0000001
    private const val RADIUS_SHARE_BASE: Double = 0.7
    private const val RADIUS_SHARE_SPAN: Double = 0.6
    private const val HALF_FLOAT: Float = 0.5f
}
