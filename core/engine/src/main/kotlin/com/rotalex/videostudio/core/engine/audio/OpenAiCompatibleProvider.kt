package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.AsrRequest
import com.rotalex.videostudio.core.domain.AsrResult
import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult
import java.io.ByteArrayOutputStream
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * OpenAI-compatible speech provider over HTTP.
 *
 * Speech posts JSON to `/v1/audio/speech` (`model`, `input`, `voice`,
 * optional `speed`; seed only when [includeSeed] is set, as the
 * audio.cpp server documents it) and expects WAV bytes back.
 * Transcription posts multipart (`model`, `language`, `file`) to
 * `/v1/audio/transcriptions` and parses the JSON `text` field.
 * [baseUrl] may be a server root (`http://127.0.0.1:8080`) or an API
 * root already ending in `/v1` (`https://api.openai.com/v1`); the
 * version segment is never duplicated.
 */
open class OpenAiCompatibleProvider(
    private val baseUrl: String,
    private val apiKey: String? = null,
    private val defaultModel: String? = null,
    transport: HttpTransport? = null,
    timeoutSeconds: Long = 120,
    protected val providerId: String = "openai",
    private val includeSeed: Boolean = false,
) : TtsPort, AsrPort {
    private val httpTransport: HttpTransport = transport ?: JdkHttpTransport(timeoutSeconds)

    override suspend fun synthesize(req: TtsRequest): TtsResult {
        val model = resolveModel(req)
        val payload = buildJsonObject {
            put("model", model)
            put("input", req.text)
            put("voice", req.voice.voiceId)
            req.speed?.let { put("speed", it) }
            if (includeSeed) put("seed", AudioKeys.seed(req))
        }
        val http = post(
            url = endpoint("audio/speech"),
            body = payload.toString().encodeToByteArray(),
            contentType = "application/json",
            operation = "speech",
        )
        val stats = WavAnalyzer().analyzeBytes(http.body)
        return TtsResult(
            provider = providerId,
            model = model,
            seed = AudioKeys.seed(req),
            sha256 = sha256Hex(http.body),
            durationS = stats.durationS,
            metrics = mapOf(
                "format" to "wav",
                "sampleRate" to stats.rate.toString(),
                "words" to wordCount(req.text).toString(),
            ),
            audio = http.body,
        )
    }

    override suspend fun transcribe(req: AsrRequest): AsrResult {
        val model = resolveModel(req)
        val boundary = MULTIPART_BOUNDARY
        val body = multipartBody(boundary, model, req)
        val http = post(
            url = endpoint("audio/transcriptions"),
            body = body,
            contentType = "multipart/form-data; boundary=$boundary",
            operation = "transcription",
        )
        val text = try {
            val root = Json.parseToJsonElement(http.body.decodeToString()) as? JsonObject
            root.stringField("text")
        } catch (error: SerializationException) {
            ""
        }
        return AsrResult(text = text, language = req.language)
    }

    private fun resolveModel(req: TtsRequest): String =
        req.model ?: defaultModel
            ?: throw IllegalStateException(
                "model is required: set the request model or the provider default model",
            )

    private fun resolveModel(req: AsrRequest): String =
        reqModel(req) ?: defaultModel
            ?: throw IllegalStateException(
                "model is required: set the request model or the provider default model",
            )

    private fun reqModel(req: AsrRequest): String? = req.model

    private fun post(
        url: String,
        body: ByteArray,
        contentType: String,
        operation: String,
    ): HttpResult {
        val headers = mutableMapOf<String, String>()
        apiKey?.let { headers["Authorization"] = "Bearer $it" }
        val result = try {
            httpTransport.post(
                HttpRequestData(
                    url = url,
                    headers = headers,
                    body = body,
                    contentType = contentType,
                ),
            )
        } catch (error: Exception) {
            throw IllegalStateException("$providerId $operation request failed: ${error.message}")
        }
        if (result.status !in 200..299) {
            throw failure(result, operation)
        }
        return result
    }

    private fun failure(result: HttpResult, operation: String): IllegalStateException {
        val detail = errorMessage(result.body) ?: result.body.decodeToString().trim().take(200)
        return IllegalStateException(
            "$providerId $operation failed (HTTP ${result.status}): $detail",
        )
    }

    private fun errorMessage(body: ByteArray): String? {
        val root = try {
            Json.parseToJsonElement(body.decodeToString()) as? JsonObject
        } catch (error: SerializationException) {
            return null
        } ?: return null
        val error = root["error"] as? JsonObject
        return error.stringField("message").ifEmpty {
            (root["error"] as? JsonPrimitive)?.contentOrNull
        }
    }

    private fun endpoint(path: String): String {
        val base = baseUrl.trimEnd('/')
        return if (base.endsWith("/v1")) "$base/$path" else "$base/v1/$path"
    }

    private fun multipartBody(boundary: String, model: String, req: AsrRequest): ByteArray {
        val out = ByteArrayOutputStream()
        fun field(name: String, value: String) {
            out.write(
                "--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n"
                    .encodeToByteArray(),
            )
        }
        field("model", model)
        field("language", req.language)
        out.write(
            (
                "--$boundary\r\n" +
                    "Content-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"\r\n" +
                    "Content-Type: audio/wav\r\n\r\n"
                ).encodeToByteArray(),
        )
        out.write(req.audio)
        out.write("\r\n--$boundary--\r\n".encodeToByteArray())
        return out.toByteArray()
    }

    private fun wordCount(text: String): Int =
        text.trim().split(WHITESPACE).filter { it.isNotEmpty() }.size

    private fun JsonObject?.stringField(name: String): String =
        ((this?.get(name)) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private companion object {
        const val MULTIPART_BOUNDARY = "----VideoStudioBoundary7MA4YWxkTrZu0gW"
        val WHITESPACE = Regex("\\s+")
    }
}

/**
 * The audio.cpp server provider: the OpenAI-compatible speech surface
 * hosted by a configured `audiocpp_server` (no built-in auth), with the
 * server-documented top-level `seed` field included.
 */
class AudioCppServerProvider(
    baseUrl: String = "http://127.0.0.1:8080",
    modelId: String,
    transport: HttpTransport? = null,
    timeoutSeconds: Long = 120,
) : OpenAiCompatibleProvider(
    baseUrl = baseUrl,
    apiKey = null,
    defaultModel = modelId,
    transport = transport,
    timeoutSeconds = timeoutSeconds,
    providerId = "audiocpp",
    includeSeed = true,
)
