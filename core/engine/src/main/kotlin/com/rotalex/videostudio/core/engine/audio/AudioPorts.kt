package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.AlignRequest
import com.rotalex.videostudio.core.domain.AlignmentResult
import com.rotalex.videostudio.core.domain.AsrRequest
import com.rotalex.videostudio.core.domain.AsrResult
import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult
import com.rotalex.videostudio.core.domain.VoiceProfile
import com.rotalex.videostudio.core.domain.VoiceTestResult
import java.security.MessageDigest

/**
 * Text-to-speech boundary. Implementations: mock (deterministic sine)
 * now; z-ai, audio.cpp, and OpenAI-compatible providers in later units.
 */
interface TtsPort {
    suspend fun synthesize(req: TtsRequest): TtsResult
}

/**
 * Speech-to-text boundary.
 */
interface AsrPort {
    suspend fun transcribe(req: AsrRequest): AsrResult
}

/**
 * Text/audio alignment boundary.
 */
interface AlignmentPort {
    suspend fun align(req: AlignRequest): AlignmentResult
}

/**
 * Voice catalog boundary.
 */
interface VoicePort {
    suspend fun list(): List<VoiceProfile>
    suspend fun test(id: String): VoiceTestResult
}

/**
 * Effective request fields and the cache key shared by providers and the
 * audio cache: `sha256(provider|model|voice|speed|seed|text|format|sampleRate)`
 * over the resolved defaults.
 */
internal object AudioKeys {
    fun provider(req: TtsRequest): String = req.provider ?: "mock"

    fun model(req: TtsRequest): String = req.model ?: "sine-mock"

    fun speed(req: TtsRequest): Double = req.speed ?: req.voice.speed

    fun seed(req: TtsRequest): Int = req.seed ?: req.voice.seed

    fun key(req: TtsRequest): String = sha256Hex(
        listOf(
            provider(req),
            model(req),
            req.voice.voiceId,
            speed(req).toString(),
            seed(req).toString(),
            req.text,
            req.format,
            req.sampleRate.toString(),
        ).joinToString("|"),
    )
}

internal fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

internal fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
}
