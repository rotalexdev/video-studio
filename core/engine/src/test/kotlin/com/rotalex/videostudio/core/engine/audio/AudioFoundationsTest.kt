package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.VoiceProfile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AudioFoundationsTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `bundled catalog loads the plan role and providers`() {
        val catalog = AudioCatalogLoader().loadBundled()

        assertEquals(1, catalog.version)
        assertEquals(1, catalog.roles.size)
        val role = catalog.roles.single()
        assertEquals("tts.es.narrative", role.role)
        assertEquals("audiocpp:kokoro-es", role.defaultCandidate)
        assertEquals(
            listOf("audiocpp:kokoro-es", "openai:gpt-4o-mini-tts", "zai:tongtong"),
            role.candidates,
        )
        assertEquals("es", role.constraints?.language)
        assertEquals(true, role.constraints?.commercial)
        assertEquals(listOf("audiocpp", "openai", "zai"), catalog.providers.map { it.id })
        assertEquals(listOf(10, 20, 30), catalog.providers.map { it.priority })
        assertEquals("z-ai", catalog.providers.single { it.id == "zai" }.binary)
    }

    @Test
    fun `bundled voices load the three legacy profiles`() {
        val voices = VoiceProfileLoader().loadBundled()

        assertEquals(listOf("em_alex", "em_santa", "ef_dora"), voices.map { it.id })
        val alex = voices.first()
        assertEquals("Alex — feroz", alex.label)
        assertEquals("zai", alex.provider)
        assertEquals("tongtong", alex.voiceId)
        assertEquals(1.5, alex.speed)
        assertEquals(166, alex.wpmEst)
        assertEquals(24000, alex.sampleRate)
        assertEquals(150, voices[1].wpmEst)
        assertEquals(156, voices[2].wpmEst)
    }

    @Test
    fun `mock synthesis is deterministic and writes a wav header`() {
        val voice = VoiceProfileLoader().loadBundled().first()
        val provider = MockProvider(listOf(voice))
        val request = TtsRequest(text = "Hola mundo esto es una prueba", voice = voice)

        val first = runBlocking { provider.synthesize(request) }
        val second = runBlocking { provider.synthesize(request) }

        assertEquals(first.sha256, second.sha256)
        assertTrue(first.audio.contentEquals(second.audio))
        assertEquals("mock", first.provider)
        assertEquals("sine-mock", first.model)
        assertEquals(voice.seed, first.seed)
        assertEquals(64, first.sha256.length)

        val wav = ByteBuffer.wrap(first.audio).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(first.audio, 0, 4))
        assertEquals(1, wav.getShort(20).toInt())
        assertEquals(1, wav.getShort(22).toInt())
        assertEquals(24000, wav.getInt(24))
        assertEquals(16, wav.getShort(34).toInt())

        val words = 6
        val expectedDuration = words * 60.0 / voice.wpmEst
        assertEquals(expectedDuration, first.durationS, 0.001)
        assertEquals(44 + (first.durationS * 24000).toInt() * 2, first.audio.size)
    }

    @Test
    fun `mock synthesis changes with text`() {
        val voice = VoiceProfileLoader().loadBundled().first()
        val provider = MockProvider(listOf(voice))

        val a = runBlocking { provider.synthesize(TtsRequest(text = "Hola mundo", voice = voice)) }
        val b = runBlocking { provider.synthesize(TtsRequest(text = "Otra frase distinta", voice = voice)) }

        assertTrue(a.sha256 != b.sha256)
    }

    @Test
    fun `cache hit verifies and tampered entries miss`() {
        val voice = VoiceProfileLoader().loadBundled().first()
        val provider = MockProvider(listOf(voice))
        val cache = AudioCache(temp.resolve("cache"))
        val request = TtsRequest(text = "Frase para cachear hoy", voice = voice)
        val result = runBlocking { provider.synthesize(request) }

        assertNull(cache.get(request))

        cache.put(request, result)
        val hit = cache.get(request)
        assertNotNull(hit)
        assertTrue(hit.contentEquals(result.audio))

        val wavPath = cache.pathFor(cache.key(request))
        Files.write(wavPath, byteArrayOf(0, 0, 0, 0))
        assertNull(cache.get(request))
    }

    @Test
    fun `cache keys differ by text`() {
        val voice = VoiceProfileLoader().loadBundled().first()
        val cache = AudioCache(temp)

        val a = cache.key(TtsRequest(text = "Uno", voice = voice))
        val b = cache.key(TtsRequest(text = "Dos", voice = voice))

        assertEquals(64, a.length)
        assertTrue(a != b)
    }

    @Test
    fun `voice port lists and tests bundled voices`() {
        val provider = MockProvider()

        val voices = runBlocking { provider.list() }
        val known = runBlocking { provider.test("em_alex") }
        val unknown = runBlocking { provider.test("ghost") }

        assertEquals(listOf("em_alex", "em_santa", "ef_dora"), voices.map { it.id })
        assertTrue(known.ok)
        assertFalse(unknown.ok)
    }
}
