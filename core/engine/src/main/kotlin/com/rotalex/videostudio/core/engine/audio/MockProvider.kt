package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.AlignRequest
import com.rotalex.videostudio.core.domain.AlignmentResult
import com.rotalex.videostudio.core.domain.AlignmentSegment
import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult
import com.rotalex.videostudio.core.domain.VoiceProfile
import com.rotalex.videostudio.core.domain.VoiceTestResult
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Deterministic sine-wave TTS for tests (provider kind `mock`).
 *
 * Duration derives from the word count at the voice rate scaled by the
 * requested speed; the tone frequency derives from the request key.
 * The same request always yields the same WAV bytes and SHA-256.
 */
class MockProvider(
    private val voices: List<VoiceProfile> = VoiceProfileLoader().loadBundled(),
) : TtsPort, VoicePort, AlignmentPort {
    override suspend fun synthesize(req: TtsRequest): TtsResult {
        val provider = PROVIDER_ID
        val model = AudioKeys.model(req)
        val seed = AudioKeys.seed(req)
        val words = req.text.trim().split(WHITESPACE).filter { it.isNotEmpty() }.size
        val speedRatio = if (req.voice.speed != 0.0) AudioKeys.speed(req) / req.voice.speed else 1.0
        val effectiveWpm = req.voice.wpmEst * speedRatio
        val durationS = if (effectiveWpm > 0) words * 60.0 / effectiveWpm else 0.0
        val samples = (durationS * req.sampleRate).toInt().coerceAtLeast(0)
        val frequency = BASE_FREQUENCY_HZ +
            (AudioKeys.key(req).substring(0, 8).toLong(16) % FREQUENCY_SPAN_HZ).toDouble()

        val dataSize = samples * 2
        val buffer = ByteBuffer.allocate(HEADER_SIZE + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(1)
        buffer.putInt(req.sampleRate)
        buffer.putInt(req.sampleRate * 2)
        buffer.putShort(2)
        buffer.putShort(16)
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        for (index in 0 until samples) {
            val value = (AMPLITUDE * sin(2.0 * PI * frequency * index / req.sampleRate)).roundToInt()
            buffer.putShort(value.toShort())
        }
        val audio = buffer.array()

        return TtsResult(
            provider = provider,
            model = model,
            seed = seed,
            sha256 = sha256Hex(audio),
            durationS = durationS,
            metrics = mapOf(
                "format" to req.format,
                "sampleRate" to req.sampleRate.toString(),
                "words" to words.toString(),
            ),
            audio = audio,
        )
    }

    override suspend fun align(req: AlignRequest): AlignmentResult {
        val words = req.text.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return AlignmentResult(emptyList())
        val duration = try {
            WavAnalyzer().analyzeBytes(req.audio).durationS
        } catch (error: IllegalArgumentException) {
            throw IllegalStateException("invalid audio: ${error.message}")
        }
        val width = duration / words.size
        val segments = words.mapIndexed { index, word ->
            AlignmentSegment(
                text = word,
                startS = index * width,
                endS = (index + 1) * width,
            )
        }
        return AlignmentResult(segments)
    }

    override suspend fun list(): List<VoiceProfile> = voices

    override suspend fun test(id: String): VoiceTestResult {
        val voice = voices.firstOrNull { it.id == id }
        return if (voice != null) {
            VoiceTestResult(voiceId = id, ok = true, detail = "voice available")
        } else {
            VoiceTestResult(voiceId = id, ok = false, detail = "unknown voice")
        }
    }

    private companion object {
        const val PROVIDER_ID = "mock"
        const val HEADER_SIZE = 44
        const val AMPLITUDE = 12000
        const val BASE_FREQUENCY_HZ = 180.0
        const val FREQUENCY_SPAN_HZ = 240L
        val WHITESPACE = Regex("\\s+")
    }
}
