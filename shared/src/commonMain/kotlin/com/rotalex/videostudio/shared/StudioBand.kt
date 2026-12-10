package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.Band
import com.rotalex.videostudio.core.domain.SceneCue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/** Band styles with a dedicated synth; anything else falls back to pad. */
val BAND_STYLES: List<String> = listOf("percusion", "pad", "piano")

/** Stable seed for an account/style loop (FNV-1a over `<account>|<style>`). */
fun loopSeedFor(account: String, style: String): Int {
    var hash = 2_166_136_261u
    for (char in "$account|$style") {
        hash = hash xor char.code.toUInt()
        hash *= 16_777_619u
    }
    return (hash and 0x7fffffffu).toInt()
}

/** Linear gain for the band level: `10^(gainDb/20)`. */
fun bandGainLinear(band: Band): Double = 10.0.pow(band.gainDb / 20)

/** Linear ducking factor applied to the loop while voice plays. */
fun duckGainLinear(band: Band): Double = 10.0.pow(band.duckDb / 20)

/** Linear gain for SFX one-shots. */
fun sfxGainLinear(band: Band): Double = 10.0.pow(band.sfxDb / 20)

private class BandRng(seed: Int) {
    // Mulberry-style PRNG matching the legacy bandaPrng shape.
    private var state: Int = seed

    fun nextFloat(): Double {
        state += 0x6D2B79F5.toInt()
        var t = state
        t = (t xor (t ushr 15)) * (1 or t)
        t = t + ((t xor (t ushr 7)) * (61 or t))
        return ((t xor (t ushr 14)).toLong() and 0xffffffffL).toDouble() / 4294967296.0
    }
}

private fun normalizePeak(samples: DoubleArray, peakTarget: Double): ShortArray {
    var peak = 0.0
    for (v in samples) {
        val a = abs(v)
        if (a > peak) peak = a
    }
    val scale = if (peak > 1e-9) peakTarget / peak else 1.0
    return ShortArray(samples.size) { i ->
        (samples[i] * scale * Short.MAX_VALUE).toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()
    }
}

/**
 * Generates the deterministic 8-second soundtrack loop (mono
 * PCM16) for a style. `percusion` is the 150 BPM kick/snare/hat
 * pattern, `pad` is two detuned chords with a slow sub pulse,
 * `piano` is a 120 BPM sixteenth arpeggio with air shimmer.
 * Unknown styles fall back to pad. Peak-normalized to 0.85.
 */
fun generateBandLoop(
    seed: Int,
    style: String,
    sampleRate: Int = 24_000,
    durationS: Double = 8.0,
): ShortArray {
    val total = (sampleRate * durationS).toInt().coerceAtLeast(1)
    val samples = DoubleArray(total)
    val rng = BandRng(seed)
    when (style) {
        "percusion" -> synthPercusion(samples, rng, sampleRate, durationS)
        "piano" -> synthPiano(samples, rng, sampleRate, durationS)
        else -> synthPad(samples, rng, sampleRate, durationS)
    }
    return normalizePeak(samples, 0.85)
}

private fun synthPercusion(samples: DoubleArray, rng: BandRng, rate: Int, durationS: Double) {
    val beat = 60.0 / 150.0
    var b = 0
    while (b * beat < durationS) {
        val offset = (b * beat * rate).toInt()
        val isSnare = b % 2 == 1
        val isBass = b % 8 == 0
        val len = (rate * 0.3).toInt()
        for (i in 0 until len) {
            val pos = offset + i
            if (pos >= samples.size) break
            val t = i.toDouble() / rate
            var v = 0.0
            if (!isSnare) {
                val phase = 2.0 * PI * (46.0 * t + 104.0 * 0.032 * (1.0 - exp(-t / 0.032)))
                v = sin(phase) * exp(-t / 0.11) * 0.95
            } else {
                val nz = (rng.nextFloat() * 2.0 - 1.0) * exp(-t / 0.05)
                v = nz * 0.6 + sin(2.0 * PI * 186.0 * t) * exp(-t / 0.045) * 0.5
            }
            if (isBass && t < 0.22) {
                val bx = sin(2.0 * PI * 55.0 * t) * exp(-t / 0.16) * 0.55
                v += tanh(bx * 1.6)
            }
            samples[pos] += v
        }
        b++
    }
    val halfStep = beat / 2
    var h = 0
    while (h * halfStep < durationS) {
        val offset = (h * halfStep * rate).toInt()
        val amp = if (h % 2 == 0) 0.16 else 0.11
        val len = (rate * 0.04).toInt()
        for (i in 0 until len) {
            val pos = offset + i
            if (pos >= samples.size) break
            val t = i.toDouble() / rate
            samples[pos] += (rng.nextFloat() * 2.0 - 1.0) * exp(-t / 0.016) * amp
        }
        h++
    }
}

private fun synthPad(samples: DoubleArray, rng: BandRng, rate: Int, durationS: Double) {
    val chordA = listOf(110.0, 164.81, 220.0, 277.18)
    val chordB = listOf(98.0, 146.83, 196.0, 246.94)
    for (i in samples.indices) {
        val t = i.toDouble() / rate
        if (t >= durationS) break
        var v = 0.0
        val wA = when {
            t < 3.5 -> 1.0
            t < 4.5 -> 1.0 - (t - 3.5)
            else -> 0.0
        }
        val wB = when {
            t < 3.5 -> 0.0
            t < 4.5 -> t - 3.5
            else -> 1.0
        }
        if (wA > 0.0) {
            var va = 0.0
            for (f in chordA) {
                va += sin(2.0 * PI * f * 1.0015 * t) * 0.14 +
                    sin(2.0 * PI * f * 0.9985 * t) * 0.14 +
                    sin(2.0 * PI * f * 2.0 * t) * 0.05
            }
            v += va * minOf(1.0, t / 1.2) * wA
        }
        if (wB > 0.0) {
            val tb = t - 3.5
            var vb = 0.0
            for (f in chordB) {
                vb += sin(2.0 * PI * f * 1.0015 * tb) * 0.14 +
                    sin(2.0 * PI * f * 0.9985 * tb) * 0.14 +
                    sin(2.0 * PI * f * 2.0 * tb) * 0.05
            }
            v += vb * minOf(1.0, tb / 1.2) * wB
        }
        v += sin(2.0 * PI * 55.0 * t) * (0.18 + 0.06 * sin(2.0 * PI * 0.25 * t))
        samples[i] += v
    }
}

private fun synthPiano(samples: DoubleArray, rng: BandRng, rate: Int, durationS: Double) {
    val chords = listOf(
        listOf(349.23, 440.0, 523.25, 659.25),
        listOf(392.0, 493.88, 587.33, 783.99),
    )
    val step = 60.0 / 120.0 / 2 // sixteenth at 120 BPM = 0.25s
    var s = 0
    while (s * step < durationS) {
        if (rng.nextFloat() >= 0.12) {
            val chord = chords[(s / 16) % 2]
            val freq = chord[(rng.nextFloat() * chord.size).toInt().coerceAtMost(chord.lastIndex)]
            val vel = 0.55 + rng.nextFloat() * 0.35
            val offset = (s * step * rate).toInt()
            val len = (rate * 0.9).toInt()
            for (i in 0 until len) {
                val pos = offset + i
                if (pos >= samples.size) break
                val t = i.toDouble() / rate
                val env = minOf(1.0, t / 0.004) * exp(-t / 0.42)
                samples[pos] += (sin(2.0 * PI * freq * t) * 0.62 +
                    sin(2.0 * PI * freq * 2.0 * t) * 0.26 +
                    sin(2.0 * PI * freq * 3.0 * t) * 0.09) * env * vel * 0.5
            }
        }
        s++
    }
    for (i in samples.indices) {
        val t = i.toDouble() / rate
        samples[i] += sin(2.0 * PI * 1760.0 * t) *
            (0.5 + 0.5 * sin(2.0 * PI * 0.6 * t)) * 0.028
    }
}

/** Synthesized SFX one-shot kind for a beat id (legacy T7 mapping). */
fun sfxKindForBeat(beatId: String): String = when {
    beatId.startsWith("hook") || beatId == "primer" -> "impact"
    beatId.startsWith("cta") || beatId == "ultimo" -> "shimmer"
    else -> "tick"
}

/**
 * Synthesizes one SFX (mono PCM16, peak-normalized to 0.9):
 * `impact` (hook, 0.6s) is a pitch-swept thump with a noise
 * transient, `shimmer` (cta, 0.5s) is a rising tremolo tone,
 * `tick` (others, 0.09s) is a short 1750 Hz ping.
 */
fun generateSfx(kind: String, sampleRate: Int = 24_000): ShortArray {
    val durationS = when (kind) {
        "impact" -> 0.6
        "shimmer" -> 0.5
        else -> 0.09
    }
    val total = (sampleRate * durationS).toInt().coerceAtLeast(1)
    val samples = DoubleArray(total)
    val rng = BandRng(loopSeedFor("sfx", kind))
    for (i in 0 until total) {
        val t = i.toDouble() / sampleRate
        samples[i] = when (kind) {
            "impact" -> {
                val phase = 2.0 * PI * (46.0 * t + 92.0 * 0.05 * (1.0 - exp(-t / 0.05)))
                sin(phase) * exp(-t / 0.15) * 0.9 +
                    (rng.nextFloat() * 2.0 - 1.0) * if (t < 0.006) 0.5 else 0.0
            }
            "shimmer" -> {
                val f = 520.0 + 1040.0 * (t / durationS)
                sin(2.0 * PI * f * t) * exp(-t / 0.2) *
                    (0.55 + 0.45 * sin(2.0 * PI * 11.0 * t)) * 0.8
            }
            else -> sin(2.0 * PI * 1750.0 * t) * exp(-t / 0.014) * 0.8
        }
    }
    return normalizePeak(samples, 0.9)
}

/**
 * Resolves recipe SFX entries to `(sampleOffset, kind)` events:
 * `primer` = first cue, `ultimo` = last cue, anything else
 * matches exact beat id or `"<entry>-"` prefix (first match);
 * sorted by offset.
 */
fun sfxEventsFor(
    cues: List<SceneCue>,
    entries: List<String>,
    frameToSample: (Int) -> Int,
): List<Pair<Int, String>> {
    if (cues.isEmpty()) return emptyList()
    val sorted = cues.sortedBy { it.startFrame }
    val events = linkedMapOf<Int, String>()
    for (entry in entries) {
        val cue = when (entry) {
            "primer" -> sorted.first()
            "ultimo" -> sorted.last()
            else -> sorted.firstOrNull { it.beatId == entry || it.beatId.startsWith("$entry-") }
        } ?: continue
        events[frameToSample(cue.startFrame)] = sfxKindForBeat(cue.beatId)
    }
    return events.entries.map { it.key to it.value }.sortedBy { it.first }
}

/**
 * Mixes the band loop under [voice] (mono PCM16): the loop
 * tiles at `bandGain`, ducks by `duckGain` wherever the voice
 * is non-silent, and SFX land at their offsets at `sfxGain`.
 * Peak-rescaled if the sum exceeds full scale. Deterministic.
 */
fun mixBandWithVoice(
    voice: ShortArray,
    band: Band,
    loop: ShortArray,
    sfxEvents: List<Pair<Int, ShortArray>>,
    sampleRate: Int,
): ShortArray {
    require(loop.isNotEmpty()) { "band loop must not be empty" }
    val bandGain = bandGainLinear(band)
    val duck = duckGainLinear(band)
    val sfxGain = sfxGainLinear(band)
    val out = DoubleArray(voice.size)
    for (i in voice.indices) {
        val loopSample = loop[i % loop.size].toDouble() / Short.MAX_VALUE
        val duckFactor = if (voice[i].toInt() != 0) duck else 1.0
        out[i] = voice[i].toDouble() / Short.MAX_VALUE + loopSample * bandGain * duckFactor
    }
    for ((offset, sfx) in sfxEvents) {
        if (offset < 0 || offset >= out.size) continue
        for (j in sfx.indices) {
            val pos = offset + j
            if (pos >= out.size) break
            out[pos] += sfx[j].toDouble() / Short.MAX_VALUE * sfxGain
        }
    }
    var peak = 0.0
    for (v in out) {
        val a = abs(v)
        if (a > peak) peak = a
    }
    val scale = if (peak > 1.0) 1.0 / peak else 1.0
    return ShortArray(out.size) { i ->
        (out[i] * scale * Short.MAX_VALUE).toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()
    }
}
