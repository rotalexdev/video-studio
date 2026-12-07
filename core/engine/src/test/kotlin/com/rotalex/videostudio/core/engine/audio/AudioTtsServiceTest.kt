package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AudioTtsServiceTest {
    @TempDir
    lateinit var temp: Path

    private class CountingProvider(
        private val voices: List<com.rotalex.videostudio.core.domain.VoiceProfile>,
    ) : TtsPort {
        var calls = 0
        private val delegate = MockProvider(voices)

        override suspend fun synthesize(req: TtsRequest): TtsResult {
            calls++
            return delegate.synthesize(req)
        }
    }

    @Test
    fun `second synthesis hits the cache without calling the provider`() {
        val voice = VoiceProfileLoader().loadBundled().first()
        val provider = CountingProvider(listOf(voice))
        val service = AudioTtsService(provider, AudioCache(temp.resolve("cache")))
        val request = TtsRequest(text = "Hola mundo esto es una prueba", voice = voice)

        val first = runBlocking { service.synthesize(request) }
        val second = runBlocking { service.synthesize(request) }

        assertFalse(first.cacheHit)
        assertTrue(second.cacheHit)
        assertEquals(1, provider.calls)
        assertEquals(first.result.sha256, second.result.sha256)
        assertTrue(first.result.audio.contentEquals(second.result.audio))
        assertEquals(first.result.durationS, second.result.durationS)
        assertEquals("24000", second.result.metrics["sampleRate"])
    }

    @Test
    fun `no-cache bypass always calls the provider`() {
        val voice = VoiceProfileLoader().loadBundled().first()
        val provider = CountingProvider(listOf(voice))
        val service = AudioTtsService(provider, AudioCache(temp.resolve("cache")))
        val request = TtsRequest(text = "Hola mundo esto es una prueba", voice = voice)

        val first = runBlocking { service.synthesize(request, useCache = false) }
        val second = runBlocking { service.synthesize(request, useCache = false) }

        assertFalse(first.cacheHit)
        assertFalse(second.cacheHit)
        assertEquals(2, provider.calls)
    }

    @Test
    fun `tampered cache entry is a miss and re-synthesizes`() {
        val voice = VoiceProfileLoader().loadBundled().first()
        val provider = CountingProvider(listOf(voice))
        val cache = AudioCache(temp.resolve("cache"))
        val service = AudioTtsService(provider, cache)
        val request = TtsRequest(text = "Hola mundo esto es una prueba", voice = voice)

        val first = runBlocking { service.synthesize(request) }
        Files.write(cache.pathFor(cache.key(request)), byteArrayOf(1, 2, 3))
        val second = runBlocking { service.synthesize(request) }

        assertFalse(second.cacheHit)
        assertEquals(2, provider.calls)
        assertEquals(first.result.sha256, second.result.sha256)
    }
}
