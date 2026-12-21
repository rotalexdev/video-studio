package com.rotalex.videostudio.render

import kotlin.math.PI
import kotlin.math.sin

/**
 * Beat-timeline DSL (preset contract v2, Deliverable B §5): a card
 * choreography is declared once as immutable [Track]s and sampled
 * as a pure function of cue phase (or of [CueTiming] for
 * seconds-based windows). No builder state survives sampling;
 * sampling the same declaration at the same phase always returns
 * the same values. Every curve delegates to [Anim]/[Motion] — this
 * file implements no curve itself.
 *
 * Phase mode and seconds mode are never mixed in one timeline:
 * the sample entry point ([BeatTimeline.sample] overload) decides
 * how windows are interpreted. A timeline whose windows exceed
 * phase 1.0 is a seconds timeline; sampling it by phase throws.
 *
 * Anticipation discipline: the anticipation dip moves position or
 * scale of hero elements only — never alpha, color, or text (the
 * same discipline as overshoot curves). Settle is not a separate
 * mechanism: it is the SPRING_SETTLE / EASE_SETTLE curve choice.
 */

internal enum class CurveKind {
    LINEAR,
    EASE_OUT_CUBIC,
    EASE_IN_CUBIC,
    EASE_IN_OUT_CUBIC,
    EASE_OUT_BACK,
    EASE_SOFT_OUT,
    EASE_OVERSHOOT,
    EASE_SETTLE,
    SPRING_MORPH,
    SPRING_SOFT,
    SPRING_SNAP,
    SPRING_SETTLE,
}

internal data class Track(
    val name: String,
    val from: Float,
    val to: Float,
    val start: Float,
    val end: Float,
    val curve: CurveKind = CurveKind.EASE_OUT_CUBIC,
    /** Dip depth as a fraction of (to - from); 0 = none, else 0..0.5 (§5.2). */
    val anticipate: Float = 0f,
    /** > 0 overrides curve preset params for SPRING_* kinds (paired with [springZeta]). */
    val springOmegaT: Float = 0f,
    val springZeta: Float = 0f,
) {
    init {
        require(name.isNotBlank()) { "track '$name': name must not be blank" }
        require(end > start) { "track '$name': end ($end) must be greater than start ($start)" }
        require(start >= 0f) { "track '$name': start ($start) must be >= 0" }
        require(anticipate >= 0f && anticipate <= MAX_ANTICIPATE) {
            "track '$name': anticipate ($anticipate) must be in 0..$MAX_ANTICIPATE"
        }
        require(springOmegaT >= 0f) { "track '$name': springOmegaT ($springOmegaT) must be >= 0" }
        require(springZeta >= 0f) { "track '$name': springZeta ($springZeta) must be >= 0" }
    }

    companion object {
        const val MAX_ANTICIPATE: Float = 0.5f
    }
}

@Suppress("TooManyFunctions") // curve dispatch: phase/seconds sampling + spring presets
internal data class BeatTimeline(
    val tracks: List<Track>,
) {
    init {
        val seen = mutableSetOf<String>()
        for (track in tracks) {
            require(seen.add(track.name)) { "track '${track.name}': duplicate track name" }
        }
    }

    /** Samples windows as cue phase fractions 0..1 (§5.2). */
    fun sample(phase: Float): TimelineSample {
        for (track in tracks) {
            require(track.end <= 1f) {
                "track '${track.name}': phase-mode window end (${track.end}) must be <= 1; " +
                    "use sample(CueTiming) for seconds windows"
            }
        }
        val values = mutableMapOf<String, Float>()
        val progresses = mutableMapOf<String, Float>()
        for (track in tracks) {
            val local = Motion.segment(phase, track.start, track.end)
            putSample(values, progresses, track, easedPhase(track, local), local)
        }
        return TimelineSample(values, progresses)
    }

    /** Samples windows as seconds from cue start (§5.3). */
    fun sample(timing: CueTiming): TimelineSample {
        val values = mutableMapOf<String, Float>()
        val progresses = mutableMapOf<String, Float>()
        for (track in tracks) {
            val local = Motion.segment(timing.timeInCueS, track.start, track.end)
            putSample(values, progresses, track, easedSeconds(track, timing.timeInCueS, local), local)
        }
        return TimelineSample(values, progresses)
    }

    private fun putSample(
        values: MutableMap<String, Float>,
        progresses: MutableMap<String, Float>,
        track: Track,
        eased: Float,
        local: Float,
    ) {
        val dip =
            if (track.anticipate > 0f && local < ANTICIPATE_WINDOW) {
                val ratio = (local / ANTICIPATE_WINDOW).coerceAtMost(1f)
                -track.anticipate * sin(PI * ratio).toFloat()
            } else {
                0f
            }
        values[track.name] = track.from + (track.to - track.from) * (eased + dip)
        progresses[track.name] = eased
    }

    private fun easedPhase(
        track: Track,
        local: Float,
    ): Float =
        when (track.curve) {
            CurveKind.LINEAR -> local
            CurveKind.EASE_OUT_CUBIC -> Anim.easeOutCubic(local)
            CurveKind.EASE_IN_CUBIC -> Anim.easeInCubic(local)
            CurveKind.EASE_IN_OUT_CUBIC -> Anim.easeInOutCubic(local)
            CurveKind.EASE_OUT_BACK -> Anim.easeOutBack(local)
            CurveKind.EASE_SOFT_OUT -> Motion.easeSoftOut(local)
            CurveKind.EASE_OVERSHOOT -> Motion.easeOvershoot(local)
            CurveKind.EASE_SETTLE -> Motion.easeSettle(local)
            CurveKind.SPRING_MORPH,
            CurveKind.SPRING_SOFT,
            CurveKind.SPRING_SNAP,
            CurveKind.SPRING_SETTLE,
            -> springPhaseEased(track, local)
        }

    private fun springPhaseEased(
        track: Track,
        local: Float,
    ): Float =
        if (track.springOmegaT > 0f) {
            Motion.springPhase(local, track.springOmegaT, track.springZeta)
        } else {
            when (track.curve) {
                CurveKind.SPRING_MORPH -> Motion.springMorph(local)
                CurveKind.SPRING_SOFT -> Motion.springSoft(local)
                CurveKind.SPRING_SNAP -> Motion.springSnap(local)
                CurveKind.SPRING_SETTLE -> Motion.springSettle(local)
                else -> local
            }
        }

    private fun easedSeconds(
        track: Track,
        timeInCueS: Float,
        local: Float,
    ): Float =
        when (track.curve) {
            CurveKind.SPRING_MORPH,
            CurveKind.SPRING_SOFT,
            CurveKind.SPRING_SNAP,
            CurveKind.SPRING_SETTLE,
            -> springSecondsEased(track, timeInCueS)
            else -> easedPhase(track, local)
        }

    private fun springSecondsEased(
        track: Track,
        timeInCueS: Float,
    ): Float {
        val duration = track.end - track.start
        val localSeconds = (timeInCueS - track.start).coerceIn(0f, duration)
        val omega = if (track.springOmegaT > 0f) track.springOmegaT else presetOmega(track.curve)
        val zeta = if (track.springOmegaT > 0f) track.springZeta else presetZeta(track.curve)
        // Normalized so every seconds spring reaches its settled
        // value (`to`) exactly at window end and holds it after:
        // raw springAt(duration) freezes short windows below 1
        // (fix-batch §3). Phase mode is untouched.
        val settled = Motion.springAt(duration, omega, zeta)
        return if (settled > 0f) {
            Motion.springAt(localSeconds, omega, zeta) / settled
        } else {
            Motion.springAt(localSeconds, omega, zeta)
        }
    }

    private fun presetOmega(curve: CurveKind): Float =
        when (curve) {
            CurveKind.SPRING_MORPH -> SECONDS_MORPH_OMEGA
            CurveKind.SPRING_SOFT -> SECONDS_SOFT_OMEGA
            CurveKind.SPRING_SNAP -> SECONDS_FAST_OMEGA
            CurveKind.SPRING_SETTLE -> SECONDS_CAM_OMEGA
            else -> 0f
        }

    private fun presetZeta(curve: CurveKind): Float =
        when (curve) {
            CurveKind.SPRING_MORPH -> SECONDS_MORPH_ZETA
            CurveKind.SPRING_SOFT -> SECONDS_SOFT_ZETA
            CurveKind.SPRING_SNAP -> SECONDS_FAST_ZETA
            CurveKind.SPRING_SETTLE -> SECONDS_CAM_ZETA
            else -> 0f
        }

    companion object {
        private const val ANTICIPATE_WINDOW: Float = 0.25f
        private const val SECONDS_MORPH_OMEGA: Float = 14f
        private const val SECONDS_MORPH_ZETA: Float = 0.85f
        private const val SECONDS_SOFT_OMEGA: Float = 10f
        private const val SECONDS_SOFT_ZETA: Float = 0.7f
        private const val SECONDS_FAST_OMEGA: Float = 22f
        private const val SECONDS_FAST_ZETA: Float = 0.9f
        private const val SECONDS_CAM_OMEGA: Float = 6f
        private const val SECONDS_CAM_ZETA: Float = 1f
    }
}

internal data class TimelineSample(
    private val values: Map<String, Float>,
    private val progresses: Map<String, Float> = emptyMap(),
) {
    /** Sampled value (from/to mapped, anticipation applied). Throws on unknown name. */
    operator fun get(name: String): Float =
        values[name] ?: throw IllegalArgumentException(
            "unknown track '$name'; declared tracks: ${values.keys}",
        )

    /** Eased 0..1 window progress before from/to mapping and without anticipation. */
    fun progress(name: String): Float =
        progresses[name] ?: throw IllegalArgumentException(
            "unknown track '$name'; declared tracks: ${progresses.keys}",
        )
}

/** The only builder; declaration validation runs here and in [BeatTimeline] init. */
internal fun timeline(vararg tracks: Track): BeatTimeline = BeatTimeline(tracks.toList())

@Suppress("LongParameterList") // spec §5.1 exact helper signature
internal fun track(
    name: String,
    from: Float,
    to: Float,
    start: Float,
    end: Float,
    curve: CurveKind = CurveKind.EASE_OUT_CUBIC,
    anticipate: Float = 0f,
): Track =
    Track(
        name = name,
        from = from,
        to = to,
        start = start,
        end = end,
        curve = curve,
        anticipate = anticipate,
    )

private const val MIN_STAGGER_SPAN: Float = 0.01f

/**
 * Stagger windows reproducing `Motion.staggerPhase` raw windows
 * exactly: item i window is `[start + (end-start)*w0,
 * start + (end-start)*w1]` where `[w0, w1]` is the stagger window
 * for (i, count, span), using the same math (and span clamp) as
 * [Motion.staggerPhase]. The DSL applies the curve itself; this
 * never routes through the pre-eased `Anim.staggered`.
 */
@Suppress("LongParameterList") // spec §5.1 exact helper signature
internal fun staggerTracks(
    namePrefix: String,
    count: Int,
    from: Float,
    to: Float,
    start: Float,
    end: Float,
    span: Float,
    curve: CurveKind = CurveKind.EASE_OUT_CUBIC,
): List<Track> {
    require(namePrefix.isNotBlank()) { "track '$namePrefix': stagger name prefix must not be blank" }
    require(count > 0) { "track '$namePrefix': stagger count ($count) must be > 0" }
    val safeSpan = span.coerceIn(MIN_STAGGER_SPAN, 1f)
    val result = mutableListOf<Track>()
    for (index in 0 until count) {
        val windowStart =
            if (count <= 1) {
                0f
            } else {
                (1f - safeSpan) * index.toFloat() / (count - 1).toFloat()
            }
        val windowEnd = windowStart + safeSpan
        result.add(
            Track(
                name = "$namePrefix.$index",
                from = from,
                to = to,
                start = start + (end - start) * windowStart,
                end = start + (end - start) * windowEnd,
                curve = curve,
            ),
        )
    }
    return result
}
