package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.Band
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** Band styles with a dedicated synth; anything else falls back to percusion. */
val BAND_STYLES: List<String> = listOf("percusion", "pulse")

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
    private var state: Int = if (seed == 0) 1 else seed

    fun nextFloat(): Float {
        // LCG (Numerical Recipes constants), deterministic everywhere.
        state = (state * 1_103_515_245 + 12_345) and 0x7fffffff
        return state.toFloat() / Int.MAX_VALUE.toFloat()
    }
}

/**
 * Generates the deterministic soundtrack loop (mono PCM16):
 * an 8-second pattern seeded by [seed]. Percusion lays seeded
 * noise bursts on an eighth-note grid; pulse plays a seeded
 * square bassline. Peak-normalized to 0.9. Unknown styles fall
 * back to percusion.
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
        "pulse" -> synthPulse(samples, rng, sampleRate)
        else -> synthPercusion(samples, rng, sampleRate)
    }
    var peak = 0.0
    for (value in samples) {
        val abs = kotlin.math.abs(value)
        if (abs > peak) peak = abs
    }
    val scale = if (peak > 0.0) 0.9 / peak else 0.0
    return ShortArray(total) { index ->
        (samples[index] * scale * Short.MAX_VALUE).toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()
    }
}

private fun synthPercusion(samples: DoubleArray, rng: BandRng, sampleRate: Int) {
    val step = sampleRate / 2 // eighth notes at 120bpm
    var index = 0
    while (index < samples.size) {
        val hit = rng.nextFloat() > 0.35f
        if (hit) {
            val burst = (sampleRate * 0.03).toInt().coerceAtLeast(1)
            val accent = 0.5 + rng.nextFloat() * 0.5
            for (i in 0 until burst) {
                val pos = index + i
                if (pos >= samples.size) break
                val decay = 1.0 - i.toDouble() / burst
                samples[pos] += (rng.nextFloat() * 2.0 - 1.0) * accent * decay
            }
            // Low sine thump under some hits.
            if (rng.nextFloat() > 0.5f) {
                val thump = (sampleRate * 0.08).toInt().coerceAtLeast(1)
                for (i in 0 until thump) {
                    val pos = index + i
                    if (pos >= samples.size) break
                    val decay = 1.0 - i.toDouble() / thump
                    samples[pos] += sin(2.0 * PI * 90.0 * i / sampleRate) * 0.5 * decay
                }
            }
        }
        index += step
    }
}

private fun synthPulse(samples: DoubleArray, rng: BandRng, sampleRate: Int) {
    val scale = listOf(55.0, 65.41, 73.42, 82.41, 98.0, 110.0) // A1..A2-ish bass notes
    val step = sampleRate / 2
    var index = 0
    while (index < samples.size) {
        if (rng.nextFloat() > 0.25f) {
            val freq = scale[(rng.nextFloat() * scale.size).toInt().coerceAtMost(scale.lastIndex)]
            val length = (step * (1 + rng.nextFloat() * 1.5f)).toInt().coerceAtLeast(1)
            for (i in 0 until length) {
                val pos = index + i
                if (pos >= samples.size) break
                val phase = (freq * i.toDouble() / sampleRate) % 1.0
                val square = if (phase < 0.5) 1.0 else -1.0
                val envelope = if (i < sampleRate / 200) {
                    i.toDouble() / (sampleRate / 200)
                } else {
                    1.0
                }
                samples[pos] += square * 0.7 * envelope
            }
        }
        index += step
    }
}
