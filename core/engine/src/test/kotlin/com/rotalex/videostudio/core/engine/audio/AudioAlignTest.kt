package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.AlignRequest
import com.rotalex.videostudio.core.domain.TtsRequest
import io.mockk.any
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class AudioAlignTest {
    private val voice = VoiceProfileLoader().loadBundled().first()

    private class StubTransportProbe(
        var status: Int = 200,
        var body: ByteArray = byteArrayOf(),
    ) {
        val requests = mutableListOf<HttpRequestData>()

        val transport: HttpTransport = mockk<HttpTransport> {
            every { post(any()) } answers {
                this@StubTransportProbe.requests += firstArg<HttpRequestData>()
                HttpResult(status = this@StubTransportProbe.status, body = this@StubTransportProbe.body)
            }
        }
    }

    private fun sampleWav(text: String): ByteArray = runBlocking {
        MockProvider(listOf(voice)).synthesize(TtsRequest(text = text, voice = voice)).audio
    }

    @Test
    fun `mock alignment splits words evenly over the measured duration`() {
        val wav = sampleWav("uno dos tres cuatro")
        val expectedDuration = WavAnalyzer().analyzeBytes(wav).durationS

        val result = runBlocking {
            MockProvider(listOf(voice)).align(
                AlignRequest(text = "uno dos tres cuatro", audio = wav),
            )
        }

        assertEquals(4, result.segments.size)
        assertEquals(listOf("uno", "dos", "tres", "cuatro"), result.segments.map { it.text })
        assertEquals(0.0, result.segments.first().startS)
        assertEquals(expectedDuration, result.segments.last().endS, 0.001)
        val widths = result.segments.map { it.endS - it.startS }
        assertTrue(widths.all { kotlin.math.abs(it - widths.first()) < 0.001 }, "$widths")
    }

    @Test
    fun `mock alignment of empty text has no segments`() {
        val result = runBlocking {
            MockProvider(listOf(voice)).align(
                AlignRequest(text = "", audio = sampleWav("hola mundo")),
            )
        }

        assertTrue(result.segments.isEmpty())
    }

    @Test
    fun `mock alignment rejects unreadable audio`() {
        val error = assertFailsWith<IllegalStateException> {
            runBlocking {
                MockProvider(listOf(voice)).align(
                    AlignRequest(text = "hola", audio = byteArrayOf(1, 2, 3)),
                )
            }
        }

        assertTrue(error.message!!.contains("invalid audio"), error.message)
    }

    @Test
    fun `server alignment reads second timestamps and posts multipart`() {
        val stub = StubTransportProbe(
            body = """
                {"text":"hola mundo","words":[
                  {"word":"hola","start":0.0,"end":0.5,"start_sample":0,"end_sample":12000,"confidence":0.9},
                  {"word":"mundo","start":0.5,"end":1.2,"start_sample":12000,"end_sample":28800,"confidence":0.8}
                ]}
            """.trimIndent().encodeToByteArray(),
        )
        val provider = AudioCppAlignProvider(
            baseUrl = "http://127.0.0.1:8080",
            modelId = "qwen3-align",
            transport = stub.transport,
        )

        val result = runBlocking {
            provider.align(
                AlignRequest(text = "hola mundo", audio = byteArrayOf(1, 2, 3), language = "es"),
            )
        }

        assertEquals(2, result.segments.size)
        assertEquals("hola", result.segments[0].text)
        assertEquals(0.0, result.segments[0].startS)
        assertEquals(0.5, result.segments[0].endS)
        assertEquals(1.2, result.segments[1].endS)

        val request = stub.requests.single()
        assertEquals("http://127.0.0.1:8080/v1/audio/alignments", request.url)
        assertTrue(request.contentType.startsWith("multipart/form-data; boundary="), request.contentType)
        val bodyText = request.body.decodeToString()
        assertTrue(bodyText.contains("name=\"text\""), bodyText)
        assertTrue(bodyText.contains("hola mundo"), bodyText)
        assertTrue(bodyText.contains("qwen3-align"), bodyText)
        assertTrue(bodyText.contains("filename=\"audio.wav\""), bodyText)
    }

    @Test
    fun `server alignment converts sample offsets when seconds are absent`() {
        val stub = StubTransportProbe(
            body = """
                {"sample_rate":24000,"words":[
                  {"word":"hola","start_sample":12000,"end_sample":24000,"confidence":0.5}
                ]}
            """.trimIndent().encodeToByteArray(),
        )
        val provider = AudioCppAlignProvider(
            baseUrl = "http://127.0.0.1:8080",
            modelId = "qwen3-align",
            transport = stub.transport,
        )

        val result = runBlocking {
            provider.align(AlignRequest(text = "hola", audio = byteArrayOf(1)))
        }

        assertEquals(0.5, result.segments.single().startS)
        assertEquals(1.0, result.segments.single().endS)
    }

    @Test
    fun `server alignment http errors surface the server message`() {
        val stub = StubTransportProbe(
            status = 400,
            body = """{"error":{"message":"align model required"}}""".encodeToByteArray(),
        )
        val provider = AudioCppAlignProvider(
            baseUrl = "http://127.0.0.1:8080",
            modelId = "qwen3-align",
            transport = stub.transport,
        )

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { provider.align(AlignRequest(text = "hola", audio = byteArrayOf(1))) }
        }

        assertTrue(error.message!!.contains("400"), error.message)
        assertTrue(error.message!!.contains("align model required"), error.message)
    }

    @Test
    fun `factory resolves mock and server alignment`() {
        val factory = AudioProviderFactory(binaryLocator = { _, _ -> Path.of("/fake/bin") })

        assertTrue(factory.createAlign("mock") is MockProvider)
        assertTrue(
            factory.createAlign(
                "audiocpp-server",
                AudioProviderConfig(model = "qwen3-align"),
            ) is AudioCppAlignProvider,
        )
    }

    @Test
    fun `factory rejects unsupported and unconfigured alignment`() {
        val factory = AudioProviderFactory(binaryLocator = { _, _ -> Path.of("/fake/bin") })

        val zaiError = assertFailsWith<IllegalArgumentException> {
            factory.createAlign("zai")
        }
        assertTrue(zaiError.message!!.contains("does not support alignment"), zaiError.message)

        val modelError = assertFailsWith<IllegalArgumentException> {
            factory.createAlign("audiocpp-server")
        }
        assertTrue(modelError.message!!.contains("model"), modelError.message)

        val unknownError = assertFailsWith<IllegalArgumentException> {
            factory.createAlign("bogus")
        }
        assertTrue(unknownError.message!!.contains("Unknown provider"), unknownError.message)
    }
}
