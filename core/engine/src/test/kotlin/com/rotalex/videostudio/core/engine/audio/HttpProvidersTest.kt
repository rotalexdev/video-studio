package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.AsrRequest
import com.rotalex.videostudio.core.domain.TtsRequest
import io.mockk.any
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test

class HttpProvidersTest {
    private val voice = VoiceProfileLoader().loadBundled().first()

    private class StubTransportProbe(
        var status: Int = 200,
        var body: ByteArray = byteArrayOf(),
        var failWith: Exception? = null,
    ) {
        val requests = mutableListOf<HttpRequestData>()

        val transport: HttpTransport = mockk<HttpTransport> {
            every { post(any()) } answers {
                val request = firstArg<HttpRequestData>()
                this@StubTransportProbe.requests += request
                this@StubTransportProbe.failWith?.let { throw it }
                HttpResult(status = this@StubTransportProbe.status, body = this@StubTransportProbe.body)
            }
        }
    }

    private fun sampleWav(): ByteArray = runBlocking {
        MockProvider(listOf(voice)).synthesize(
            TtsRequest(text = "Hola mundo esto es una prueba", voice = voice),
        ).audio
    }

    private fun kajson(body: ByteArray) =
        Json.parseToJsonElement(body.decodeToString()).jsonObject

    @Test
    fun `audiocpp speech posts json and measures the wav`() {
        val wav = sampleWav()
        val stub = StubTransportProbe(body = wav)
        val provider = AudioCppServerProvider(
            baseUrl = "http://127.0.0.1:8080",
            modelId = "kokoro",
            transport = stub.transport,
        )

        val result = runBlocking {
            provider.synthesize(TtsRequest(text = "Hola mundo", voice = voice))
        }

        val request = stub.requests.single()
        assertEquals("http://127.0.0.1:8080/v1/audio/speech", request.url)
        assertEquals("application/json", request.contentType)
        assertFalse("Authorization" in request.headers)
        val payload = kajson(request.body)
        assertEquals("kokoro", payload["model"]?.jsonPrimitive?.content)
        assertEquals("Hola mundo", payload["input"]?.jsonPrimitive?.content)
        assertEquals("tongtong", payload["voice"]?.jsonPrimitive?.content)
        assertEquals(0, payload["seed"]?.jsonPrimitive?.intOrNull)
        assertEquals(null, payload["speed"])

        assertEquals("audiocpp", result.provider)
        assertEquals("kokoro", result.model)
        assertEquals(sha256Hex(wav), result.sha256)
        assertTrue(result.durationS > 0)
    }

    @Test
    fun `openai speech sends bearer auth, speed, and no seed`() {
        val stub = StubTransportProbe(body = sampleWav())
        val provider = OpenAiCompatibleProvider(
            baseUrl = "https://api.openai.com/v1",
            apiKey = "secret-test",
            defaultModel = "gpt-4o-mini-tts",
            transport = stub.transport,
        )

        val result = runBlocking {
            provider.synthesize(
                TtsRequest(text = "Hola", voice = voice, speed = 1.2, seed = 3),
            )
        }

        val request = stub.requests.single()
        assertEquals("https://api.openai.com/v1/audio/speech", request.url)
        assertEquals("Bearer secret-test", request.headers["Authorization"])
        val payload = kajson(request.body)
        assertEquals("gpt-4o-mini-tts", payload["model"]?.jsonPrimitive?.content)
        assertEquals(1.2, payload["speed"]?.jsonPrimitive?.doubleOrNull)
        assertEquals(null, payload["seed"])
        assertEquals("openai", result.provider)
    }

    @Test
    fun `openai speech without any model fails before sending`() {
        val stub = StubTransportProbe(body = sampleWav())
        val provider = OpenAiCompatibleProvider(
            baseUrl = "https://api.openai.com/v1",
            transport = stub.transport,
        )

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { provider.synthesize(TtsRequest(text = "Hola", voice = voice)) }
        }

        assertTrue(error.message!!.contains("model"), error.message)
        assertTrue(stub.requests.isEmpty())
    }

    @Test
    fun `http errors surface status and server message`() {
        val stub = StubTransportProbe(
            status = 500,
            body = """{"error":{"message":"model overloaded","type":"server_error"}}"""
                .encodeToByteArray(),
        )
        val provider = AudioCppServerProvider(
            baseUrl = "http://127.0.0.1:8080",
            modelId = "kokoro",
            transport = stub.transport,
        )

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { provider.synthesize(TtsRequest(text = "Hola", voice = voice)) }
        }

        assertTrue(error.message!!.contains("500"), error.message)
        assertTrue(error.message!!.contains("model overloaded"), error.message)
    }

    @Test
    fun `transport failures are wrapped as request failures`() {
        val stub = StubTransportProbe(failWith = IOException("connect refused"))
        val provider = OpenAiCompatibleProvider(
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o-mini-tts",
            transport = stub.transport,
        )

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { provider.synthesize(TtsRequest(text = "Hola", voice = voice)) }
        }

        assertTrue(error.message!!.contains("connect refused"), error.message)
    }

    @Test
    fun `transcription uploads multipart and parses text`() {
        val stub = StubTransportProbe(body = """{"text":"hola mundo"}""".encodeToByteArray())
        val provider = AudioCppServerProvider(
            baseUrl = "http://127.0.0.1:8080",
            modelId = "kokoro",
            transport = stub.transport,
        )

        val result = runBlocking {
            provider.transcribe(AsrRequest(audio = byteArrayOf(1, 2, 3)))
        }

        assertEquals("hola mundo", result.text)
        assertEquals("es", result.language)
        val request = stub.requests.single()
        assertEquals("http://127.0.0.1:8080/v1/audio/transcriptions", request.url)
        assertTrue(request.contentType.startsWith("multipart/form-data; boundary="), request.contentType)
        val bodyText = request.body.decodeToString()
        assertTrue(bodyText.contains("name=\"model\""), bodyText)
        assertTrue(bodyText.contains("kokoro"), bodyText)
        assertTrue(bodyText.contains("name=\"language\""), bodyText)
        assertTrue(bodyText.contains("filename=\"audio.wav\""), bodyText)
        assertTrue(request.body.containsSubsequence(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `transcription http errors surface the server message`() {
        val stub = StubTransportProbe(
            status = 400,
            body = """{"error":{"message":"bad audio"}}""".encodeToByteArray(),
        )
        val provider = OpenAiCompatibleProvider(
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "whisper-1",
            transport = stub.transport,
        )

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { provider.transcribe(AsrRequest(audio = byteArrayOf(1))) }
        }

        assertTrue(error.message!!.contains("400"), error.message)
        assertTrue(error.message!!.contains("bad audio"), error.message)
    }

    private fun ByteArray.containsSubsequence(needle: ByteArray): Boolean {
        if (needle.isEmpty() || size < needle.size) return false
        for (start in 0..size - needle.size) {
            var matches = true
            for (offset in needle.indices) {
                if (this[start + offset] != needle[offset]) {
                    matches = false
                    break
                }
            }
            if (matches) return true
        }
        return false
    }
}
