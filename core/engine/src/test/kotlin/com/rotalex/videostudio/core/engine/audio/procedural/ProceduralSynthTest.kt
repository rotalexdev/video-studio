package com.rotalex.videostudio.core.engine.audio.procedural

import com.rotalex.videostudio.core.engine.audio.WavAnalyzer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProceduralSynthTest {
    @Test
    fun sameSeedSameParamsByteIdentical() {
        val first = ProceduralSynth.render("pulse", seed = 7L, durationS = 0.5)
        val second = ProceduralSynth.render("pulse", seed = 7L, durationS = 0.5)
        assertTrue(first.wavBytes.contentEquals(second.wavBytes))
        assertEquals(first.sha256, second.sha256)
        assertEquals(64, first.sha256.length)
    }

    @Test
    fun differentSeedDifferentPatternBytes() {
        val first = ProceduralSynth.render("pulse", seed = 7L, durationS = 0.5)
        val second = ProceduralSynth.render("pulse", seed = 8L, durationS = 0.5)
        assertFalse(first.wavBytes.contentEquals(second.wavBytes))
        assertTrue(first.sha256 != second.sha256)
    }

    @Test
    fun wavContractStereo48kExactFramesAndCleanEdges() {
        val result = ProceduralSynth.render("arp", seed = 7L, durationS = 0.5)
        val bytes = result.wavBytes
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))
        assertEquals(2, buffer.getShort(22).toInt())
        assertEquals(48000, buffer.getInt(24))
        assertEquals(16, buffer.getShort(34).toInt())
        assertEquals(24000, result.frames)
        assertEquals(44 + 24000 * 4, bytes.size)
        val stats = WavAnalyzer().analyzeBytes(bytes)
        assertEquals(2, stats.channels)
        assertEquals(48000, stats.rate)
        assertEquals(0.5, stats.durationS, 0.001)
        val firstSample = buffer.getShort(44).toInt()
        val lastIndex = bytes.size - 2
        val lastSample = buffer.getShort(lastIndex).toInt()
        assertEquals(0, firstSample)
        assertEquals(0, lastSample)
    }

    @Test
    fun everyPresetRespectsCeilingAndDeclaredRmsRange() {
        val ranges =
            mapOf(
                "pulse" to (-32.0 to -5.0),
                "arp" to (-32.0 to -5.0),
                "pad" to (-32.0 to -5.0),
                "sfx-sweep" to (-40.0 to -5.0),
                "sfx-blip" to (-40.0 to -5.0),
                "sfx-noise" to (-40.0 to -5.0),
            )
        for ((name, range) in ranges) {
            val result = ProceduralSynth.render(name, seed = 11L, durationS = 2.0)
            val stats = WavAnalyzer().analyzeBytes(result.wavBytes)
            assertTrue(stats.peakDbfs <= -1.0, "$name peak ${stats.peakDbfs} dBFS above -1")
            assertTrue(
                stats.rmsDbfs in range.first..range.second,
                "$name rms ${stats.rmsDbfs} dBFS outside declared $range",
            )
        }
    }

    @Test
    fun sequencerOnsetsLandOnExactSampleBoundaries() {
        assertEquals(0, ProceduralSynth.onsetSample(0, 120.0, 4))
        assertEquals(6000, ProceduralSynth.onsetSample(1, 120.0, 4))
        assertEquals(12000, ProceduralSynth.onsetSample(2, 120.0, 4))
        assertEquals(25714, ProceduralSynth.onsetSample(3, 84.0, 4))
    }

    @Test
    fun silentPatternRendersActualSilence() {
        val silent = ProceduralSynth.PRESETS.getValue("pulse").copy(noteProbability = 0f)
        val mix = FloatArray(ProceduralSynth.SAMPLE_RATE / 4 * 2)
        ProceduralSynth.renderMusicForTest(mix, silent, seed = 7L, tempoBpm = 120.0, frames = mix.size / 2)
        assertTrue(mix.all { it == 0f })
    }

    @Test
    fun adsrReachesSustainAndReleasesToZero() {
        val spec = EnvelopeSpec(attackS = 0.01, decayS = 0.05, sustainLevel = 0.6, releaseS = 0.1)
        val length = 48000
        assertEquals(0.0, ProceduralVoices.envelopeValue(0, length, spec, 48000), 1e-12)
        assertEquals(0.5, ProceduralVoices.envelopeValue(240, length, spec, 48000), 1e-9)
        assertEquals(1.0, ProceduralVoices.envelopeValue(480, length, spec, 48000), 1e-9)
        assertEquals(0.6, ProceduralVoices.envelopeValue(480 + 2400, length, spec, 48000), 1e-9)
        assertEquals(0.6, ProceduralVoices.envelopeValue(20000, length, spec, 48000), 1e-9)
        assertTrue(ProceduralVoices.envelopeValue(length - 1, length, spec, 48000) < 0.001)
        assertEquals(0.0, ProceduralVoices.envelopeValue(length, length, spec, 48000), 0.0)
    }

    @Test
    fun karplusStrongPluckDecays() {
        val spec =
            VoiceSpec(
                kind = VoiceKind.PLUCK,
                waveform = Waveform.SINE,
                envelope = EnvelopeSpec(attackS = 0.001, decayS = 0.0, sustainLevel = 1.0, releaseS = 0.05),
                fmRatio = 1.0,
                fmIndex = 0.0,
                filterCutoffHz = 0.0,
                gain = 1.0,
                freqEndHz = null,
            )
        val buffer = ProceduralVoices.renderNote(spec, 220.0, seed = 7L, sampleCount = 48000, sampleRate = 48000)
        val headRms = rmsOf(buffer, 0, 4800)
        val tailRms = rmsOf(buffer, 43200, 4800)
        assertTrue(headRms > 0.05, "pluck head rms $headRms")
        assertTrue(tailRms < headRms * 0.5, "pluck did not decay: head=$headRms tail=$tailRms")
    }

    @Test
    fun filteredNoiseIsQuieterThanRawNoiseAtSameGain() {
        val base =
            VoiceSpec(
                kind = VoiceKind.NOISE,
                waveform = Waveform.SINE,
                envelope = EnvelopeSpec(attackS = 0.0, decayS = 0.0, sustainLevel = 1.0, releaseS = 0.0),
                fmRatio = 1.0,
                fmIndex = 0.0,
                filterCutoffHz = 3000.0,
                gain = 1.0,
                freqEndHz = null,
            )
        val filtered = ProceduralVoices.renderNote(base, 440.0, seed = 7L, sampleCount = 48000, sampleRate = 48000)
        val raw =
            ProceduralVoices.renderNote(
                base.copy(filterCutoffHz = 200000.0),
                440.0,
                seed = 7L,
                sampleCount = 48000,
                sampleRate = 48000,
            )
        val filteredRms = rmsOf(buffer = filtered, from = 0, count = 48000)
        val rawRms = rmsOf(buffer = raw, from = 0, count = 48000)
        assertTrue(filteredRms < rawRms * 0.8, "filtered $filteredRms vs raw $rawRms")
    }

    @Test
    fun fmSidebandsExceedCarrierAtHighIndex() {
        val spec =
            VoiceSpec(
                kind = VoiceKind.FM,
                waveform = Waveform.SINE,
                envelope = EnvelopeSpec(attackS = 0.0, decayS = 0.0, sustainLevel = 1.0, releaseS = 0.0),
                fmRatio = 1.0,
                fmIndex = 2.2,
                filterCutoffHz = 0.0,
                gain = 1.0,
                freqEndHz = null,
            )
        val buffer = ProceduralVoices.renderNote(spec, 440.0, seed = 7L, sampleCount = 4800, sampleRate = 48000)
        val carrier = magnitudeAt(buffer, 48000, 440.0)
        val upperSideband = magnitudeAt(buffer, 48000, 880.0)
        assertTrue(carrier > 0.0)
        assertTrue(upperSideband > carrier * 0.5, "sideband $upperSideband vs carrier $carrier")
    }

    @Test
    fun oscillatorShapesAtKnownPhases() {
        val dt = 440.0 / 48000.0
        assertEquals(1.0, ProceduralVoices.oscillatorSample(Waveform.SINE, 0.25, dt), 1e-9)
        assertEquals(0.0, ProceduralVoices.oscillatorSample(Waveform.TRIANGLE, 0.25, dt), 1e-9)
        assertEquals(1.0, ProceduralVoices.oscillatorSample(Waveform.SQUARE, 0.25, dt), 1e-9)
        assertEquals(0.0, ProceduralVoices.oscillatorSample(Waveform.SAW, 0.5, dt), 1e-9)
        assertEquals(-1.0, ProceduralVoices.oscillatorSample(Waveform.SQUARE, 0.75, dt), 1e-9)
    }

    @Test
    fun namedRejectionsForBadInput() {
        val unknown =
            assertFailsWith<ProceduralException> { ProceduralSynth.render("nope", seed = 7L) }
        assertEquals(ProceduralRejection.UNKNOWN_PRESET, unknown.rejection)

        val longDuration =
            assertFailsWith<ProceduralException> { ProceduralSynth.render("pulse", seed = 7L, durationS = 301.0) }
        assertEquals(ProceduralRejection.DURATION_OUT_OF_RANGE, longDuration.rejection)

        val zeroDuration =
            assertFailsWith<ProceduralException> { ProceduralSynth.render("pulse", seed = 7L, durationS = 0.0) }
        assertEquals(ProceduralRejection.DURATION_OUT_OF_RANGE, zeroDuration.rejection)

        val slowTempo =
            assertFailsWith<ProceduralException> { ProceduralSynth.render("pulse", seed = 7L, tempoBpm = 39.0) }
        assertEquals(ProceduralRejection.TEMPO_OUT_OF_RANGE, slowTempo.rejection)

        val fastTempo =
            assertFailsWith<ProceduralException> { ProceduralSynth.render("pulse", seed = 7L, tempoBpm = 241.0) }
        assertEquals(ProceduralRejection.TEMPO_OUT_OF_RANGE, fastTempo.rejection)

        val nanTempo =
            assertFailsWith<ProceduralException> { ProceduralSynth.render("pulse", seed = 7L, tempoBpm = Double.NaN) }
        assertEquals(ProceduralRejection.NON_FINITE_PARAMETER, nanTempo.rejection)

        val infiniteDuration =
            assertFailsWith<ProceduralException> {
                ProceduralSynth.render("pulse", seed = 7L, durationS = Double.POSITIVE_INFINITY)
            }
        assertEquals(ProceduralRejection.NON_FINITE_PARAMETER, infiniteDuration.rejection)
    }

    private fun rmsOf(
        buffer: DoubleArray,
        from: Int,
        count: Int,
    ): Double {
        var sum = 0.0
        var index = from
        while (index < from + count && index < buffer.size) {
            sum += buffer[index] * buffer[index]
            index++
        }
        return sqrt(sum / count.toDouble())
    }

    private fun magnitudeAt(
        buffer: DoubleArray,
        sampleRate: Int,
        freqHz: Double,
    ): Double {
        var real = 0.0
        var imaginary = 0.0
        var index = 0
        while (index < buffer.size) {
            val angle = 2.0 * PI * freqHz * index.toDouble() / sampleRate.toDouble()
            real += buffer[index] * cos(angle)
            imaginary -= buffer[index] * sin(angle)
            index++
        }
        return sqrt(real * real + imaginary * imaginary)
    }
}
