package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.AsrRequest
import com.rotalex.videostudio.core.domain.AsrResult
import com.rotalex.videostudio.core.domain.AudioCatalog
import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult
import com.rotalex.videostudio.core.domain.VoiceProfile
import com.rotalex.videostudio.core.engine.audio.AudioCache
import com.rotalex.videostudio.core.engine.audio.AudioCatalogLoader
import com.rotalex.videostudio.core.engine.audio.AudioProviderConfig
import com.rotalex.videostudio.core.engine.audio.AudioProviderFactory
import com.rotalex.videostudio.core.engine.audio.AudioTtsService
import com.rotalex.videostudio.core.engine.audio.VoiceProfileLoader
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import java.nio.file.Path
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The `POST /api/audio/tts` body: a [TtsRequest] by voice id or
 * explicit profile, plus the provider selection the CLI exposes as
 * flags (`--provider`, `--model`, `--base-url`, `--family`,
 * `--model-path`). Unspecified provider defaults to `mock`.
 */
@Serializable
data class TtsApiRequest(
    val text: String,
    val voiceId: String? = null,
    val voice: VoiceProfile? = null,
    val provider: String? = null,
    val model: String? = null,
    val baseUrl: String? = null,
    val family: String? = null,
    val modelPath: String? = null,
    val apiKeyEnv: String? = null,
    val speed: Double? = null,
    val seed: Int? = null,
    val format: String = "wav",
    val sampleRate: Int = 24000,
)

/**
 * The `POST /api/audio/asr` body: base64 audio plus provider
 * selection. Raw binary uploads are out of scope for the shell,
 * which records and encodes in the browser.
 */
@Serializable
data class AsrApiRequest(
    val audioBase64: String,
    val language: String = "es",
    val model: String? = null,
    val provider: String? = null,
    val baseUrl: String? = null,
    val family: String? = null,
    val modelPath: String? = null,
    val apiKeyEnv: String? = null,
)

/**
 * The `POST /api/audio/tts` response: the `audio tts --json`
 * metadata plus the synthesized audio, base64-encoded so the shell
 * receives bytes and provenance in one payload.
 */
@Serializable
data class TtsApiResponse(
    val provider: String,
    val model: String,
    val seed: Int,
    val sha256: String,
    val durationS: Double,
    val format: String,
    val sampleRate: Int,
    val audioBase64: String,
)

/**
 * The audio boundary the studio routes call. The default wiring
 * resolves providers through [AudioProviderFactory] (synthesis in
 * front of the workspace [AudioCache] when a cache dir is given);
 * tests inject fakes so CI never needs a provider binary.
 * `audiocpp_server` is never exposed directly (§14.6): the shell
 * talks to Ktor, Ktor talks to the local provider.
 */
class StudioAudioServices(
    val synthesize: suspend (TtsApiRequest, VoiceProfile) -> TtsResult,
    val transcribe: suspend (AsrApiRequest, ByteArray) -> AsrResult,
    val voices: () -> List<VoiceProfile>,
    val catalog: () -> AudioCatalog,
) {
    companion object {
        fun defaults(cacheDir: Path? = null): StudioAudioServices {
            val voiceLoader = VoiceProfileLoader()
            val catalogLoader = AudioCatalogLoader()
            fun config(
                model: String?,
                baseUrl: String?,
                family: String?,
                modelPath: String?,
                apiKeyEnv: String?,
            ): AudioProviderConfig = AudioProviderConfig(
                family = family,
                modelPath = modelPath?.let { Path.of(it) },
                baseUrl = baseUrl,
                model = model,
                apiKey = apiKeyEnv?.let { System.getenv(it) },
            )
            return StudioAudioServices(
                synthesize = { api, voice ->
                    val port = AudioProviderFactory(voiceLoader.loadBundled()).createTts(
                        api.provider ?: "mock",
                        config(api.model, api.baseUrl, api.family, api.modelPath, api.apiKeyEnv),
                    )
                    val request = TtsRequest(
                        text = api.text,
                        voice = voice,
                        provider = api.provider,
                        model = api.model,
                        speed = api.speed,
                        seed = api.seed,
                        format = api.format,
                        sampleRate = api.sampleRate,
                    )
                    if (cacheDir != null) {
                        AudioTtsService(port, AudioCache(cacheDir)).synthesize(request).result
                    } else {
                        port.synthesize(request)
                    }
                },
                transcribe = { api, audio ->
                    val port = AudioProviderFactory(voiceLoader.loadBundled()).createAsr(
                        api.provider ?: "mock",
                        config(api.model, api.baseUrl, api.family, api.modelPath, api.apiKeyEnv),
                    )
                    port.transcribe(
                        AsrRequest(audio = audio, language = api.language, model = api.model),
                    )
                },
                voices = { voiceLoader.loadBundled() },
                catalog = { catalogLoader.loadBundled() },
            )
        }
    }
}

/**
 * Audio API (§14.5): bundled model catalog and voices for pickers,
 * TTS synthesis, and ASR transcription. Provider configuration
 * errors answer `400` with the factory's message.
 */
fun Route.studioAudioRoutes(
    audio: StudioAudioServices,
    authToken: String?,
    json: Json,
) {
    suspend fun ApplicationCall.respondError(status: HttpStatusCode, message: String) {
        respondText(
            json.encodeToString(ApiError(message)),
            ContentType.Application.Json,
            status,
        )
    }

    get("/api/audio/models") {
        if (!call.checkStudioToken(authToken, json)) return@get
        call.respondText(json.encodeToString(audio.catalog()), ContentType.Application.Json)
    }

    get("/api/audio/voices") {
        if (!call.checkStudioToken(authToken, json)) return@get
        call.respondText(json.encodeToString(audio.voices()), ContentType.Application.Json)
    }

    post("/api/audio/tts") {
        if (!call.checkStudioToken(authToken, json)) return@post
        val request = try {
            json.decodeFromString<TtsApiRequest>(call.receiveTextLimited(MAX_AUDIO_BODY_BYTES) ?: return@post)
        } catch (decodeError: Exception) {
            call.respondError(HttpStatusCode.BadRequest, "invalid tts request: ${decodeError.message}")
            return@post
        }
        if (request.text.isBlank()) {
            call.respondError(HttpStatusCode.BadRequest, "text is required")
            return@post
        }
        val voice = request.voice ?: run {
            val voiceId = request.voiceId
            if (voiceId == null) {
                call.respondError(HttpStatusCode.BadRequest, "voiceId or voice is required")
                return@post
            }
            val resolved = audio.voices().firstOrNull { it.id == voiceId }
            if (resolved == null) {
                call.respondError(HttpStatusCode.BadRequest, "unknown voice: $voiceId")
                return@post
            }
            resolved
        }
        val result = try {
            audio.synthesize(request, voice)
        } catch (providerError: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, providerError.message ?: "invalid tts provider")
            return@post
        } catch (providerError: Exception) {
            call.respondError(HttpStatusCode.BadGateway, providerError.message ?: "tts provider failed")
            return@post
        }
        call.respondText(
            json.encodeToString(
                TtsApiResponse(
                    provider = result.provider,
                    model = result.model,
                    seed = result.seed,
                    sha256 = result.sha256,
                    durationS = result.durationS,
                    format = request.format,
                    sampleRate = request.sampleRate,
                    audioBase64 = Base64.getEncoder().encodeToString(result.audio),
                ),
            ),
            ContentType.Application.Json,
        )
    }

    post("/api/audio/asr") {
        if (!call.checkStudioToken(authToken, json)) return@post
        val request = try {
            json.decodeFromString<AsrApiRequest>(call.receiveTextLimited(MAX_AUDIO_BODY_BYTES) ?: return@post)
        } catch (decodeError: Exception) {
            call.respondError(HttpStatusCode.BadRequest, "invalid asr request: ${decodeError.message}")
            return@post
        }
        val audioBytes = try {
            Base64.getDecoder().decode(request.audioBase64)
        } catch (decodeError: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, "invalid audioBase64: ${decodeError.message}")
            return@post
        }
        if (audioBytes.isEmpty()) {
            call.respondError(HttpStatusCode.BadRequest, "audio is required")
            return@post
        }
        val result = try {
            audio.transcribe(request, audioBytes)
        } catch (providerError: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, providerError.message ?: "invalid asr provider")
            return@post
        } catch (providerError: Exception) {
            call.respondError(HttpStatusCode.BadGateway, providerError.message ?: "asr provider failed")
            return@post
        }
        call.respondText(json.encodeToString(result), ContentType.Application.Json)
    }
}

/** OpenAPI descriptors for the audio routes. */
internal val audioRouteDescriptors =
    listOf(
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/audio/models",
            summary = "Audio model catalog",
            response = AudioCatalog.serializer(),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/audio/voices",
            summary = "List voice profiles",
            response = ListSerializer(VoiceProfile.serializer()),
        ),
        ApiRouteDescriptor(
            method = "POST",
            path = "/api/audio/tts",
            summary = "Synthesize speech",
            request = TtsApiRequest.serializer(),
            response = TtsApiResponse.serializer(),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
        ),
        ApiRouteDescriptor(
            method = "POST",
            path = "/api/audio/asr",
            summary = "Transcribe audio",
            request = AsrApiRequest.serializer(),
            response = AsrResult.serializer(),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
        ),
    )
