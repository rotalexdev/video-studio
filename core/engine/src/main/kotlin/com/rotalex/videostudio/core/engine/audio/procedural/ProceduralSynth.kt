package com.rotalex.videostudio.core.engine.audio.procedural

import com.rotalex.videostudio.core.engine.audio.sha256Hex
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt

/** Why a procedural render request was rejected, before any file exists. */
enum class ProceduralRejection {
    UNKNOWN_PRESET,
    DURATION_OUT_OF_RANGE,
    TEMPO_OUT_OF_RANGE,
    NON_FINITE_PARAMETER,
}

/** Named rejection: callers and the CLI map it to a precise error and exit code. */
class ProceduralException(
    val rejection: ProceduralRejection,
    message: String,
) : IllegalArgumentException(message)

/** Music beds sequence patterns; SFX presets render one one-shot. */
enum class PresetKind { MUSIC, SFX }

/**
 * One named synthesis preset as plain data: voice, scale, pattern
 * density, envelope, gain and pan are fields, never code branches
 * per preset. Ranges are validated on every render.
 */
data class Preset(
    val name: String,
    val kind: PresetKind,
    val waveform: Waveform,
    val voice: VoiceKind,
    val rootMidi: Int,
    val scale: List<Int>,
    val stepsPerBeat: Int,
    val noteProbability: Float,
    val noteLengthBeats: Float,
    val octaveSpan: Int,
    val envelope: EnvelopeSpec,
    val fmRatio: Double,
    val fmIndex: Double,
    val filterCutoffHz: Double,
    val gain: Double,
    val panLeft: Double,
    val panRight: Double,
    val defaultTempoBpm: Double,
    val defaultDurationS: Double,
    val sweepEndMidi: Int?,
)

/** Rendered WAV plus its provenance: bytes, seed, preset, exact frame count and content hash. */
data class ProceduralResult(
    val wavBytes: ByteArray,
    val seed: Long,
    val preset: String,
    val frames: Int,
    val sha256: String,
)

/**
 * Deterministic seeded synthesis to stereo PCM16 WAV at 48 kHz:
 * the sequencer derives pattern onsets from tempo on an exact
 * sample grid (`round(step * samplesPerStep)`), the pattern and
 * every noise excitation come from [Mulberry32] streams seeded by
 * the request seed, and voices are pure functions of their
 * parameters. Same seed + same parameters always render
 * byte-identical WAV bytes on any JVM. Output is a music bed,
 * not a final mix: peak is ceilinged to -1 dBFS here, loudness
 * normalization belongs to the later mix stage.
 */
object ProceduralSynth {
    /** Sample rate of every render, matching the render audio gate. */
    const val SAMPLE_RATE: Int = 48000

    /** Hard duration cap in seconds; longer requests are rejected by name. */
    const val MAX_DURATION_S: Double = 300.0

    /** Minimum tempo in BPM. */
    const val MIN_BPM: Double = 40.0

    /** Maximum tempo in BPM. */
    const val MAX_BPM: Double = 240.0

    /** Peak ceiling in linear amplitude: exactly -1 dBFS. */
    const val CEILING_LINEAR: Double = 0.8912509381337456

    /** Default seed when the caller does not supply one (CLI default). */
    const val DEFAULT_SEED: Long = 7L

    @Suppress("MagicNumber")
    private val MINOR_PENTATONIC: List<Int> = listOf(0, 3, 5, 7, 10)
    private val SINGLE_NOTE: List<Int> = listOf(0)

    /** Registered presets by name: three music beds plus three SFX one-shots. */
    val PRESETS: Map<String, Preset> =
        listOf(
            Preset(
                name = "pulse",
                kind = PresetKind.MUSIC,
                waveform = Waveform.SQUARE,
                voice = VoiceKind.OSCILLATOR,
                rootMidi = 57,
                scale = MINOR_PENTATONIC,
                stepsPerBeat = 4,
                noteProbability = 0.75f,
                noteLengthBeats = 0.45f,
                octaveSpan = 1,
                envelope = EnvelopeSpec(attackS = 0.005, decayS = 0.05, sustainLevel = 0.7, releaseS = 0.08),
                fmRatio = 1.0,
                fmIndex = 0.0,
                filterCutoffHz = 0.0,
                gain = 0.5,
                panLeft = 1.0,
                panRight = 1.0,
                defaultTempoBpm = 124.0,
                defaultDurationS = 30.0,
                sweepEndMidi = null,
            ),
            Preset(
                name = "arp",
                kind = PresetKind.MUSIC,
                waveform = Waveform.SINE,
                voice = VoiceKind.PLUCK,
                rootMidi = 57,
                scale = MINOR_PENTATONIC,
                stepsPerBeat = 4,
                noteProbability = 0.9f,
                noteLengthBeats = 0.3f,
                octaveSpan = 2,
                envelope = EnvelopeSpec(attackS = 0.001, decayS = 0.0, sustainLevel = 1.0, releaseS = 0.12),
                fmRatio = 1.0,
                fmIndex = 0.0,
                filterCutoffHz = 0.0,
                gain = 0.55,
                panLeft = 0.9,
                panRight = 0.9,
                defaultTempoBpm = 132.0,
                defaultDurationS = 30.0,
                sweepEndMidi = null,
            ),
            Preset(
                name = "pad",
                kind = PresetKind.MUSIC,
                waveform = Waveform.SINE,
                voice = VoiceKind.FM,
                rootMidi = 45,
                scale = MINOR_PENTATONIC,
                stepsPerBeat = 4,
                noteProbability = 0.5f,
                noteLengthBeats = 4.0f,
                octaveSpan = 0,
                envelope = EnvelopeSpec(attackS = 1.2, decayS = 0.5, sustainLevel = 0.8, releaseS = 1.5),
                fmRatio = 1.0,
                fmIndex = 1.8,
                filterCutoffHz = 0.0,
                gain = 0.34,
                panLeft = 0.85,
                panRight = 0.85,
                defaultTempoBpm = 84.0,
                defaultDurationS = 30.0,
                sweepEndMidi = null,
            ),
            Preset(
                name = "sfx-sweep",
                kind = PresetKind.SFX,
                waveform = Waveform.SINE,
                voice = VoiceKind.OSCILLATOR,
                rootMidi = 57,
                scale = SINGLE_NOTE,
                stepsPerBeat = 1,
                noteProbability = 1f,
                noteLengthBeats = 1f,
                octaveSpan = 0,
                envelope = EnvelopeSpec(attackS = 0.01, decayS = 0.1, sustainLevel = 0.85, releaseS = 0.2),
                fmRatio = 1.0,
                fmIndex = 0.0,
                filterCutoffHz = 0.0,
                gain = 0.6,
                panLeft = 1.0,
                panRight = 1.0,
                defaultTempoBpm = 120.0,
                defaultDurationS = 1.0,
                sweepEndMidi = 81,
            ),
            Preset(
                name = "sfx-blip",
                kind = PresetKind.SFX,
                waveform = Waveform.SINE,
                voice = VoiceKind.OSCILLATOR,
                rootMidi = 81,
                scale = SINGLE_NOTE,
                stepsPerBeat = 1,
                noteProbability = 1f,
                noteLengthBeats = 1f,
                octaveSpan = 0,
                envelope = EnvelopeSpec(attackS = 0.002, decayS = 0.03, sustainLevel = 0.4, releaseS = 0.15),
                fmRatio = 1.0,
                fmIndex = 0.0,
                filterCutoffHz = 0.0,
                gain = 0.65,
                panLeft = 1.0,
                panRight = 1.0,
                defaultTempoBpm = 120.0,
                defaultDurationS = 0.5,
                sweepEndMidi = null,
            ),
            Preset(
                name = "sfx-noise",
                kind = PresetKind.SFX,
                waveform = Waveform.SINE,
                voice = VoiceKind.NOISE,
                rootMidi = 69,
                scale = SINGLE_NOTE,
                stepsPerBeat = 1,
                noteProbability = 1f,
                noteLengthBeats = 1f,
                octaveSpan = 0,
                envelope = EnvelopeSpec(attackS = 0.001, decayS = 0.06, sustainLevel = 0.35, releaseS = 0.3),
                fmRatio = 1.0,
                fmIndex = 0.0,
                filterCutoffHz = 3200.0,
                gain = 0.5,
                panLeft = 1.0,
                panRight = 1.0,
                defaultTempoBpm = 120.0,
                defaultDurationS = 0.8,
                sweepEndMidi = null,
            ),
        ).associateBy { it.name }

    /** Looks up a preset by name or throws [ProceduralRejection.UNKNOWN_PRESET]. */
    fun preset(name: String): Preset =
        PRESETS[name]
            ?: throw ProceduralException(
                ProceduralRejection.UNKNOWN_PRESET,
                "unknown preset '$name' (known: ${PRESETS.keys.sorted().joinToString(", ")})",
            )

    /**
     * Exact sample boundary of sequencer [step] at [tempoBpm]:
     * `round(step * samplesPerBeat / stepsPerBeat)` with
     * `samplesPerBeat = SAMPLE_RATE * 60 / tempoBpm`. Pure
     * function of its inputs.
     */
    fun onsetSample(
        step: Int,
        tempoBpm: Double,
        stepsPerBeat: Int,
    ): Int {
        val samplesPerStep = SAMPLE_RATE * SECONDS_PER_MINUTE / (tempoBpm * stepsPerBeat.toDouble())
        return (step.toDouble() * samplesPerStep).roundToInt()
    }

    /**
     * Renders one WAV: validates first (named rejections, nothing
     * written anywhere before this returns), sequences/synthesizes
     * deterministically, applies raised-cosine head/tail fades and
     * the -1 dBFS ceiling gain, then encodes stereo PCM16.
     * Same inputs always produce identical bytes and sha256.
     */
    fun render(
        presetName: String,
        seed: Long,
        tempoBpm: Double? = null,
        durationS: Double? = null,
    ): ProceduralResult {
        val resolved = preset(presetName)
        val tempo = tempoBpm ?: resolved.defaultTempoBpm
        val duration = durationS ?: resolved.defaultDurationS
        val rejection: Pair<ProceduralRejection, String>? =
            when {
                !tempo.isFinite() || !duration.isFinite() ->
                    ProceduralRejection.NON_FINITE_PARAMETER to
                        "tempo and duration must be finite (tempo=$tempoBpm, duration=$durationS)"
                duration <= ZERO || duration > MAX_DURATION_S ->
                    ProceduralRejection.DURATION_OUT_OF_RANGE to
                        "duration $duration outside (0, $MAX_DURATION_S] seconds"
                tempo < MIN_BPM || tempo > MAX_BPM ->
                    ProceduralRejection.TEMPO_OUT_OF_RANGE to
                        "tempo $tempo outside [$MIN_BPM, $MAX_BPM] BPM"
                else -> null
            }
        if (rejection != null) {
            throw ProceduralException(rejection.first, rejection.second)
        }
        val frames = (duration * SAMPLE_RATE.toDouble()).roundToInt()
        if (frames < 1) {
            throw ProceduralException(
                ProceduralRejection.DURATION_OUT_OF_RANGE,
                "duration $duration rounds to zero frames",
            )
        }
        val mix = FloatArray(frames * CHANNELS)
        if (resolved.kind == PresetKind.MUSIC) {
            renderMusic(mix, resolved, seed, tempo, frames)
        } else {
            renderSfx(mix, resolved, seed, frames)
        }
        applyFadesAndCeiling(mix, frames)
        val bytes = encodeWav(mix, frames)
        return ProceduralResult(
            wavBytes = bytes,
            seed = seed,
            preset = resolved.name,
            frames = frames,
            sha256 = sha256Hex(bytes),
        )
    }

    internal fun renderMusic(
        mix: FloatArray,
        preset: Preset,
        seed: Long,
        tempoBpm: Double,
        frames: Int,
    ) {
        val samplesPerStep = SAMPLE_RATE * SECONDS_PER_MINUTE / (tempoBpm * preset.stepsPerBeat.toDouble())
        val rng = Mulberry32(seed)
        var step = ZERO_INT
        while (true) {
            val onset = onsetSample(step, tempoBpm, preset.stepsPerBeat)
            if (onset >= frames) break
            if (rng.nextFloat().toDouble() < preset.noteProbability.toDouble()) {
                val degreeCount = preset.scale.size * (preset.octaveSpan + 1)
                val degree = rng.nextInt(degreeCount)
                val midi =
                    preset.rootMidi + preset.scale[degree % preset.scale.size] +
                        OCTAVE_SEMITONES * (degree / preset.scale.size)
                val lengthSamples =
                    (preset.noteLengthBeats.toDouble() * samplesPerStep).roundToInt().coerceAtLeast(1)
                val noteSeed = seed xor (step.toLong() * NOTE_SEED_MULTIPLIER)
                val buffer =
                    ProceduralVoices.renderNote(
                        voiceSpecOf(preset),
                        midiFreq(midi),
                        noteSeed,
                        lengthSamples,
                        SAMPLE_RATE,
                    )
                mixBuffer(mix, buffer, onset, preset.panLeft, preset.panRight, frames)
            }
            step++
        }
    }

    private fun renderSfx(
        mix: FloatArray,
        preset: Preset,
        seed: Long,
        frames: Int,
    ) {
        val buffer =
            ProceduralVoices.renderNote(
                voiceSpecOf(preset),
                midiFreq(preset.rootMidi),
                seed,
                frames,
                SAMPLE_RATE,
            )
        mixBuffer(mix, buffer, ZERO_INT, preset.panLeft, preset.panRight, frames)
    }

    private fun voiceSpecOf(preset: Preset): VoiceSpec =
        VoiceSpec(
            kind = preset.voice,
            waveform = preset.waveform,
            envelope = preset.envelope,
            fmRatio = preset.fmRatio,
            fmIndex = preset.fmIndex,
            filterCutoffHz = preset.filterCutoffHz,
            gain = preset.gain,
            freqEndHz = preset.sweepEndMidi?.let { midiFreq(it) },
        )

    private fun midiFreq(midi: Int): Double =
        CONCERT_PITCH_HZ * TWO.pow((midi - CONCERT_PITCH_MIDI).toDouble() / OCTAVE_SEMITONES.toDouble())

    @Suppress("LongParameterList")
    private fun mixBuffer(
        mix: FloatArray,
        buffer: DoubleArray,
        onset: Int,
        panLeft: Double,
        panRight: Double,
        frames: Int,
    ) {
        var index = ZERO_INT
        while (index < buffer.size) {
            val frame = onset + index
            if (frame >= frames) break
            mix[frame * CHANNELS] += (buffer[index] * panLeft).toFloat()
            mix[frame * CHANNELS + 1] += (buffer[index] * panRight).toFloat()
            index++
        }
    }

    private fun applyFadesAndCeiling(
        mix: FloatArray,
        frames: Int,
    ) {
        val fade = minOf(FADE_SAMPLES, frames / QUARTER_DIVISOR).coerceAtLeast(1)
        var index = ZERO_INT
        while (index < fade) {
            val progress = index.toDouble() / fade.toDouble()
            val gain = HALF - HALF * cos(PI * progress)
            val headFrame = index
            val tailFrame = frames - 1 - index
            mix[headFrame * CHANNELS] = (mix[headFrame * CHANNELS] * gain).toFloat()
            mix[headFrame * CHANNELS + 1] = (mix[headFrame * CHANNELS + 1] * gain).toFloat()
            mix[tailFrame * CHANNELS] = (mix[tailFrame * CHANNELS] * gain).toFloat()
            mix[tailFrame * CHANNELS + 1] = (mix[tailFrame * CHANNELS + 1] * gain).toFloat()
            index++
        }
        var peak = ZERO
        for (value in mix) {
            val magnitude = abs(value.toDouble())
            if (magnitude > peak) peak = magnitude
        }
        if (peak > CEILING_LINEAR) {
            val scale = (CEILING_LINEAR / peak).toFloat()
            var sample = ZERO_INT
            while (sample < mix.size) {
                mix[sample] *= scale
                sample++
            }
        }
    }

    private fun encodeWav(
        mix: FloatArray,
        frames: Int,
    ): ByteArray {
        val dataSize = frames * CHANNELS * BYTES_PER_SAMPLE
        val buffer = ByteBuffer.allocate(HEADER_SIZE + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(RIFF_SIZE_OFFSET + dataSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(FMT_CHUNK_SIZE)
        buffer.putShort(1)
        buffer.putShort(CHANNELS.toShort())
        buffer.putInt(SAMPLE_RATE)
        buffer.putInt(SAMPLE_RATE * CHANNELS * BYTES_PER_SAMPLE)
        buffer.putShort((CHANNELS * BYTES_PER_SAMPLE).toShort())
        buffer.putShort(BITS_PER_SAMPLE.toShort())
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        var sample = ZERO_INT
        while (sample < mix.size) {
            val pcm = (mix[sample].toDouble().coerceIn(-1.0, 1.0) * PCM_SCALE).roundToInt()
            buffer.putShort(pcm.toShort())
            sample++
        }
        return buffer.array()
    }

    private const val ZERO_INT: Int = 0
    private const val ZERO: Double = 0.0
    private const val CHANNELS: Int = 2
    private const val BYTES_PER_SAMPLE: Int = 2
    private const val BITS_PER_SAMPLE: Int = 16
    private const val HEADER_SIZE: Int = 44
    private const val PCM_SCALE: Double = 32767.0
    private const val SECONDS_PER_MINUTE: Double = 60.0
    private const val OCTAVE_SEMITONES: Int = 12
    private const val CONCERT_PITCH_HZ: Double = 440.0
    private const val CONCERT_PITCH_MIDI: Int = 69
    private const val TWO: Double = 2.0
    private const val HALF: Double = 0.5
    private const val RIFF_SIZE_OFFSET: Int = 36
    private const val FMT_CHUNK_SIZE: Int = 16
    private const val FADE_SAMPLES: Int = 480
    private const val QUARTER_DIVISOR: Int = 4
    private const val NOTE_SEED_MULTIPLIER: Long = -7046029254386353131L
}
