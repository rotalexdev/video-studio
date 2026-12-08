package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.AsrRequest
import com.rotalex.videostudio.core.domain.AsrResult
import com.rotalex.videostudio.core.domain.AudioCatalog
import com.rotalex.videostudio.core.domain.ProviderConfig
import com.rotalex.videostudio.core.domain.RoleBinding
import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult
import com.rotalex.videostudio.core.domain.VoiceProfile
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioAudioTest {

    @TempDir
    lateinit var temp: Path

    private val sampleVoice = VoiceProfile(
        id = "em_alex",
        label = "Alex",
        voiceId = "em_alex",
        speed = 1.1,
        wpmEst = 160,
    )

    private var lastAsr: AsrRequest? = null
    private var lastTts: TtsRequest? = null

    private fun fakeServices(
        synthesize: suspend (TtsApiRequest, VoiceProfile) -> TtsResult = { _, _ ->
            TtsResult(
                provider = "fake",
                model = "fake-model",
                seed = 7,
                sha256 = "abc123",
                durationS = 1.5,
                audio = byteArrayOf(1, 2, 3),
            )
        },
        transcribe: suspend (AsrApiRequest, ByteArray) -> AsrResult = { api, audio ->
            AsrResult(text = "hola mundo", language = api.language, confidence = 0.9)
        },
    ): StudioAudioServices = StudioAudioServices(
        synthesize = { api, voice ->
            lastTts = TtsRequest(
                text = api.text,
                voice = voice,
                provider = api.provider,
                model = api.model,
                speed = api.speed,
                seed = api.seed,
                format = api.format,
                sampleRate = api.sampleRate,
            )
            synthesize(api, voice)
        },
        transcribe = { api, audio ->
            lastAsr = AsrRequest(audio = audio, language = api.language, model = api.model)
            transcribe(api, audio)
        },
        voices = { listOf(sampleVoice) },
        catalog = {
            AudioCatalog(
                version = 1,
                roles = listOf(
                    RoleBinding(
                        role = "tts.es.narrative",
                        candidates = listOf("audiocpp:kokoro-es"),
                        defaultCandidate = "audiocpp:kokoro-es",
                    ),
                ),
                providers = listOf(
                    ProviderConfig(id = "audiocpp", kind = "audiocpp-cli", binary = "audiocpp_cli"),
                ),
            )
        },
    )

    @Test
    fun `models and voices come from the injected services`() = testApplication {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                audio = fakeServices(),
            )
        }

        val models = client.get("/api/audio/models")
        val modelsBody = models.bodyAsText()
        assertEquals(HttpStatusCode.OK, models.status, "models body: $modelsBody")
        assertTrue(modelsBody.contains("tts.es.narrative"), "models body: $modelsBody")
        assertTrue(modelsBody.contains("audiocpp:kokoro-es"), "models body: $modelsBody")
        assertTrue(modelsBody.contains("\"audiocpp\""), "models body: $modelsBody")

        val voices = client.get("/api/audio/voices")
        val voicesBody = voices.bodyAsText()
        assertEquals(HttpStatusCode.OK, voices.status, "voices body: $voicesBody")
        assertTrue(voicesBody.contains("\"id\":\"em_alex\""), "voices body: $voicesBody")
        assertTrue(voicesBody.contains("\"voice\":\"em_alex\""), "voices body: $voicesBody")
    }

    @Test
    fun `tts resolves voices validates and returns metadata plus audio`() = testApplication {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                audio = fakeServices(),
            )
        }

        val ok = client.post("/api/audio/tts") {
            contentType(ContentType.Application.Json)
            setBody("""{"text":"Hola mundo","voiceId":"em_alex","provider":"fake","seed":7}""")
        }
        val okBody = ok.bodyAsText()
        assertEquals(HttpStatusCode.OK, ok.status, "tts body: $okBody")
        assertTrue(okBody.contains("\"provider\":\"fake\""), "tts body: $okBody")
        assertTrue(okBody.contains("\"sha256\":\"abc123\""), "tts body: $okBody")
        assertTrue(okBody.contains("\"durationS\":1.5"), "tts body: $okBody")
        assertTrue(okBody.contains("\"audioBase64\":\"AQID\""), "tts body: $okBody")
        assertEquals("em_alex", lastTts?.voice?.id)
        assertEquals(7, lastTts?.seed)

        val explicit = client.post("/api/audio/tts") {
            contentType(ContentType.Application.Json)
            setBody(
                """{"text":"Hola","voice":{"id":"custom","label":"Custom","voice":"v1","speed":1.0,"wpmEst":150}}""",
            )
        }
        assertEquals(HttpStatusCode.OK, explicit.status, "explicit body: ${explicit.bodyAsText()}")
        assertEquals("custom", lastTts?.voice?.id)

        val unknownVoice = client.post("/api/audio/tts") {
            contentType(ContentType.Application.Json)
            setBody("""{"text":"Hola","voiceId":"nope"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, unknownVoice.status)
        assertTrue(unknownVoice.bodyAsText().contains("nope"))

        val noVoice = client.post("/api/audio/tts") {
            contentType(ContentType.Application.Json)
            setBody("""{"text":"Hola"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, noVoice.status)

        val blank = client.post("/api/audio/tts") {
            contentType(ContentType.Application.Json)
            setBody("""{"text":"  ","voiceId":"em_alex"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, blank.status)

        val malformed = client.post("/api/audio/tts") {
            contentType(ContentType.Application.Json)
            setBody("""{"text":}""")
        }
        assertEquals(HttpStatusCode.BadRequest, malformed.status)
    }

    @Test
    fun `tts provider configuration errors answer 400`() = testApplication {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                audio = fakeServices(
                    synthesize = { _, _ ->
                        throw IllegalArgumentException(
                            "Unknown provider: nope (expected mock, zai, audiocpp, audiocpp-server, or openai)",
                        )
                    },
                ),
            )
        }

        val response = client.post("/api/audio/tts") {
            contentType(ContentType.Application.Json)
            setBody("""{"text":"Hola","voiceId":"em_alex","provider":"nope"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue(response.bodyAsText().contains("Unknown provider"))
    }

    @Test
    fun `asr transcribes base64 audio and validates input`() = testApplication {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                audio = fakeServices(),
            )
        }

        val ok = client.post("/api/audio/asr") {
            contentType(ContentType.Application.Json)
            setBody("""{"audioBase64":"AAE=","language":"en","provider":"fake"}""")
        }
        val okBody = ok.bodyAsText()
        assertEquals(HttpStatusCode.OK, ok.status, "asr body: $okBody")
        assertTrue(okBody.contains("\"text\":\"hola mundo\""), "asr body: $okBody")
        assertTrue(okBody.contains("\"language\":\"en\""), "asr body: $okBody")
        assertEquals("en", lastAsr?.language)
        assertTrue(lastAsr?.audio?.contentEquals(byteArrayOf(0, 1)) == true)

        val empty = client.post("/api/audio/asr") {
            contentType(ContentType.Application.Json)
            setBody("""{"audioBase64":""}""")
        }
        assertEquals(HttpStatusCode.BadRequest, empty.status)

        val garbage = client.post("/api/audio/asr") {
            contentType(ContentType.Application.Json)
            setBody("""{"audioBase64":"%%%not-base64%%%"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, garbage.status)

        val malformed = client.post("/api/audio/asr") {
            contentType(ContentType.Application.Json)
            setBody("""{"audioBase64":}""")
        }
        assertEquals(HttpStatusCode.BadRequest, malformed.status)
    }

    @Test
    fun `audio routes require the session token`() = testApplication {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                authToken = "s3cret-token",
                audio = fakeServices(),
            )
        }

        assertEquals(HttpStatusCode.OK, client.get("/api/health").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/audio/models").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/audio/voices").status)
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.post("/api/audio/tts") {
                contentType(ContentType.Application.Json)
                setBody("""{"text":"Hola","voiceId":"em_alex"}""")
            }.status,
        )
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.post("/api/audio/asr") {
                contentType(ContentType.Application.Json)
                setBody("""{"audioBase64":"AAE="}""")
            }.status,
        )
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.get("/api/audio/models") { header("X-Studio-Token", "wrong") }.status,
        )
        assertEquals(
            HttpStatusCode.OK,
            client.get("/api/audio/models") { header("X-Studio-Token", "s3cret-token") }.status,
        )
    }

    @Test
    fun `default wiring serves the bundled catalog`() = testApplication {
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")))
        }

        val modelsBody = client.get("/api/audio/models").bodyAsText()
        assertTrue(modelsBody.contains("tts.es.narrative"), "bundled models: $modelsBody")
        assertTrue(modelsBody.contains("audiocpp"), "bundled models: $modelsBody")

        val voicesBody = client.get("/api/audio/voices").bodyAsText()
        assertTrue(voicesBody.isNotBlank())
        assertTrue(voicesBody.contains("\"voice\""), "bundled voices: $voicesBody")
    }

    @Test
    fun `tts with the mock provider synthesizes wav bytes`() = testApplication {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                audio = fakeServices(),
            )
        }

        val request = TtsApiRequest(text = "Hola mundo de prueba", voiceId = "em_alex")
        val ok = client.post("/api/audio/tts") {
            contentType(ContentType.Application.Json)
            setBody(Json { encodeDefaults = true }.encodeToString(request))
        }
        assertEquals(HttpStatusCode.OK, ok.status)
        val body = ok.bodyAsText()
        assertTrue(body.contains("\"audioBase64\""), "mock body: $body")
    }
}
