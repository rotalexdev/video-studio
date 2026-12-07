package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult

/**
 * The outcome of a cached synthesis: the result plus whether it was
 * served from the verified cache without calling the provider.
 */
data class CachedTtsOutcome(
    val result: TtsResult,
    val cacheHit: Boolean,
)

/**
 * Synthesizes speech through a [TtsPort] with the [AudioCache] in front.
 *
 * A verified cache hit returns without calling the provider; a miss
 * (absent, tampered, or bypassed) synthesizes and stores the result.
 */
class AudioTtsService(
    private val provider: TtsPort,
    private val cache: AudioCache? = null,
) {
    suspend fun synthesize(req: TtsRequest, useCache: Boolean = true): CachedTtsOutcome {
        if (useCache && cache != null) {
            cache.getResult(req)?.let { cached ->
                return CachedTtsOutcome(result = cached, cacheHit = true)
            }
        }
        val result = provider.synthesize(req)
        if (useCache && cache != null) {
            cache.put(req, result)
        }
        return CachedTtsOutcome(result = result, cacheHit = false)
    }
}
