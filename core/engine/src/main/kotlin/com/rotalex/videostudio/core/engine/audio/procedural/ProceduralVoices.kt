package com.rotalex.videostudio.core.engine.audio.procedural

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Oscillator shapes. Square/saw use PolyBLEP anti-aliasing
 * (declared approach); triangle is naive piecewise (inherently
 * low aliasing).
 */
enum class Waveform { SINE, TRIANGLE, SQUARE, SAW }

/** Voice families rendered by [ProceduralVoices.renderNote]. */
enum class VoiceKind { OSCILLATOR, FM, PLUCK, NOISE }

/** ADSR envelope segment lengths in seconds plus sustain level 0..1. */
data class EnvelopeSpec(
    val attackS: Double,
    val decayS: Double,
    val sustainLevel: Double,
    val releaseS: Double,
)

/** Everything one note render needs; presets carry these fields as data. */
internal data class VoiceSpec(
    val kind: VoiceKind,
    val waveform: Waveform,
    val envelope: EnvelopeSpec,
    val fmRatio: Double,
    val fmIndex: Double,
    val filterCutoffHz: Double,
    val gain: Double,
    val freqEndHz: Double?,
)

/**
 * Pure voice primitives: every function is a deterministic function
 * of its parameters (and, for noise/pluck excitation, a
 * [Mulberry32] stream seeded per note). No hidden state survives a
 * call — a fresh render rebuilds every stream from the seed.
 */
@Suppress("TooManyFunctions")
internal object ProceduralVoices {
    /**
     * One oscillator sample at normalized phase [phase01] in [0, 1)
     * with per-sample phase increment [dt] (= freq/sampleRate).
     * Square/saw are PolyBLEP anti-aliased; sine is exact;
     * triangle is the naive piecewise form.
     */
    fun oscillatorSample(
        waveform: Waveform,
        phase01: Double,
        dt: Double,
    ): Double =
        when (waveform) {
            Waveform.SINE -> sin(TWO_PI * phase01)
            Waveform.TRIANGLE -> triangle(phase01)
            Waveform.SQUARE -> square(phase01, dt)
            Waveform.SAW -> 2.0 * phase01 - 1.0 - polyBlep(phase01, dt)
        }

    /**
     * ADSR envelope value at sample [index] of a note lasting
     * [noteLengthSamples]: linear attack, linear decay to the
     * sustain level, sustain hold, linear release over the final
     * segment. Zero-length segments are instant. Pure function.
     */
    fun envelopeValue(
        index: Int,
        noteLengthSamples: Int,
        spec: EnvelopeSpec,
        sampleRate: Int,
    ): Double {
        if (index < 0 || index >= noteLengthSamples) return ZERO
        val attack = (spec.attackS * sampleRate).toInt()
        val decay = (spec.decayS * sampleRate).toInt()
        val release = (spec.releaseS * sampleRate).toInt()
        val releaseStart = noteLengthSamples - release
        return when {
            attack > 0 && index < attack -> index.toDouble() / attack.toDouble()
            decay > 0 && index < attack + decay -> {
                val decayProgress = (index - attack).toDouble() / decay.toDouble()
                1.0 - (1.0 - spec.sustainLevel) * decayProgress
            }
            release > 0 && index >= releaseStart -> {
                val releaseProgress = (index - releaseStart).toDouble() / release.toDouble()
                spec.sustainLevel * (1.0 - releaseProgress)
            }
            else -> spec.sustainLevel
        }
    }

    /**
     * Renders one mono note: [VoiceSpec.kind] voice at [freqHz]
     * (exponentially sweeping to `freqEndHz` when set), excited by
     * a [Mulberry32] stream seeded with [seed] for pluck/noise,
     * shaped by the spec envelope and gain. Pure function of its
     * inputs — identical inputs render identical buffers.
     */
    fun renderNote(
        spec: VoiceSpec,
        freqHz: Double,
        seed: Long,
        sampleCount: Int,
        sampleRate: Int,
    ): DoubleArray {
        if (sampleCount <= 0) return DoubleArray(sampleCount)
        val raw =
            when (spec.kind) {
                VoiceKind.OSCILLATOR -> renderOscillator(spec, freqHz, sampleCount, sampleRate)
                VoiceKind.FM -> renderFm(spec, freqHz, sampleCount, sampleRate)
                VoiceKind.PLUCK -> renderPluck(freqHz, seed, sampleCount, sampleRate)
                VoiceKind.NOISE -> renderNoise(spec, seed, sampleCount, sampleRate)
            }
        val buffer = DoubleArray(sampleCount)
        var index = ZERO_INT
        while (index < sampleCount) {
            val envelope = envelopeValue(index, sampleCount, spec.envelope, sampleRate)
            buffer[index] = raw[index] * envelope * spec.gain
            index++
        }
        return buffer
    }

    private fun sweepFactorOf(
        spec: VoiceSpec,
        freqHz: Double,
        sampleCount: Int,
    ): Double =
        if (spec.freqEndHz != null && spec.freqEndHz != freqHz) {
            (spec.freqEndHz / freqHz).pow(1.0 / sampleCount.toDouble())
        } else {
            1.0
        }

    private fun renderOscillator(
        spec: VoiceSpec,
        freqHz: Double,
        sampleCount: Int,
        sampleRate: Int,
    ): DoubleArray {
        val buffer = DoubleArray(sampleCount)
        val sweepFactor = sweepFactorOf(spec, freqHz, sampleCount)
        var freq = freqHz
        var phase01 = ZERO
        var index = ZERO_INT
        while (index < sampleCount) {
            val dt = freq / sampleRate.toDouble()
            buffer[index] = oscillatorSample(spec.waveform, phase01, dt)
            phase01 += dt
            if (phase01 >= ONE) phase01 -= phase01.toInt().toDouble()
            freq *= sweepFactor
            index++
        }
        return buffer
    }

    private fun renderFm(
        spec: VoiceSpec,
        freqHz: Double,
        sampleCount: Int,
        sampleRate: Int,
    ): DoubleArray {
        val buffer = DoubleArray(sampleCount)
        val sweepFactor = sweepFactorOf(spec, freqHz, sampleCount)
        var freq = freqHz
        var carrierPhase = ZERO
        var modulatorPhase = ZERO
        var index = ZERO_INT
        while (index < sampleCount) {
            val dt = freq / sampleRate.toDouble()
            buffer[index] = sin(carrierPhase + spec.fmIndex * sin(modulatorPhase))
            carrierPhase += TWO_PI * dt
            modulatorPhase += TWO_PI * dt * spec.fmRatio
            freq *= sweepFactor
            index++
        }
        return buffer
    }

    private fun renderPluck(
        freqHz: Double,
        seed: Long,
        sampleCount: Int,
        sampleRate: Int,
    ): DoubleArray {
        val delayLength = (sampleRate.toDouble() / freqHz).toInt().coerceAtLeast(MIN_DELAY_SAMPLES)
        val delay = DoubleArray(delayLength)
        val noise = Mulberry32(seed)
        var fill = ZERO_INT
        while (fill < delayLength) {
            delay[fill] = noise.nextFloat().toDouble() * TWO - 1.0
            fill++
        }
        val buffer = DoubleArray(sampleCount)
        var index = ZERO_INT
        while (index < sampleCount) {
            buffer[index] = pluckSample(delay, index % delayLength)
            index++
        }
        return buffer
    }

    private fun renderNoise(
        spec: VoiceSpec,
        seed: Long,
        sampleCount: Int,
        sampleRate: Int,
    ): DoubleArray {
        val buffer = DoubleArray(sampleCount)
        val noise = Mulberry32(seed)
        val alpha = 1.0 - exp(-TWO_PI * spec.filterCutoffHz / sampleRate.toDouble())
        var filtered = ZERO
        var index = ZERO_INT
        while (index < sampleCount) {
            val white = noise.nextFloat().toDouble() * TWO - 1.0
            filtered += alpha * (white - filtered)
            buffer[index] = filtered
            index++
        }
        return buffer
    }

    private fun pluckSample(
        delay: DoubleArray,
        position: Int,
    ): Double {
        val next = if (position + 1 < delay.size) position + 1 else ZERO_INT
        val averaged = (delay[position] + delay[next]) / TWO
        delay[position] = averaged
        return averaged
    }

    private fun triangle(phase01: Double): Double {
        val wrapped = fract01(phase01 + HALF)
        return 1.0 - TRIANGLE_SLOPE * abs(wrapped - HALF)
    }

    private fun square(
        phase01: Double,
        dt: Double,
    ): Double {
        val naive = if (phase01 < HALF) 1.0 else -1.0
        return naive + polyBlep(phase01, dt) - polyBlep(phase01 - HALF, dt)
    }

    private fun polyBlep(
        phase01: Double,
        dt: Double,
    ): Double {
        val t = fract01(phase01)
        return when {
            dt <= ZERO -> ZERO
            t < dt -> {
                val x = t / dt
                2.0 * x - x * x - 1.0
            }
            t > 1.0 - dt -> {
                val x = (t - 1.0) / dt
                x * x + 2.0 * x + 1.0
            }
            else -> ZERO
        }
    }

    private fun fract01(value: Double): Double {
        val whole = value.toInt()
        val fraction = value - whole.toDouble()
        return if (fraction < ZERO) fraction + 1.0 else fraction
    }

    private const val ZERO_INT: Int = 0
    private const val ZERO: Double = 0.0
    private const val HALF: Double = 0.5
    private const val ONE: Double = 1.0
    private const val TWO: Double = 2.0
    private const val TWO_PI: Double = 6.283185307179586
    private const val MIN_DELAY_SAMPLES: Int = 2
    private const val TRIANGLE_SLOPE: Double = 4.0
}
