package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.AlignRequest
import com.rotalex.videostudio.core.domain.AlignmentResult
import com.rotalex.videostudio.core.domain.AlignmentSegment
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Forced-alignment provider over the audio.cpp server endpoint
 * `POST /v1/audio/alignments` (multipart `{model, file, text,
 * language}`; the model must be configured with `task: "align"`).
 * Word seconds come from `start`/`end` when present, else from the
 * sample offsets converted with the response (or WAV) sample rate.
 */
class AudioCppAlignProvider(
    private val baseUrl: String = "http://127.0.0.1:8080",
    private val modelId: String,
    transport: HttpTransport? = null,
    timeoutSeconds: Long = 120,
) : AlignmentPort {
    private val httpTransport: HttpTransport = transport ?: JdkHttpTransport(timeoutSeconds)

    override suspend fun align(req: AlignRequest): AlignmentResult {
        val body = MultipartBodies.build(
            fields = listOf(
                "model" to modelId,
                "language" to req.language,
                "text" to req.text,
            ),
            fileField = "file",
            filename = "audio.wav",
            fileContentType = "audio/wav",
            fileBytes = req.audio,
        )
        val result = try {
            httpTransport.post(
                HttpRequestData(
                    url = endpointUrl(baseUrl, "audio/alignments"),
                    headers = emptyMap(),
                    body = body,
                    contentType = "multipart/form-data; boundary=${MultipartBodies.BOUNDARY}",
                ),
            )
        } catch (error: Exception) {
            throw IllegalStateException("audiocpp alignment request failed: ${error.message}")
        }
        if (result.status !in 200..299) {
            throw httpFailure("audiocpp", "alignment", result)
        }

        val root = try {
            Json.parseToJsonElement(result.body.decodeToString()) as? JsonObject
        } catch (error: SerializationException) {
            null
        } ?: throw IllegalStateException("audiocpp alignment failed: unreadable response")

        val words = (root["words"] as? JsonArray)?.toList().orEmpty()
        val responseRate = root.intField("sample_rate")
        val segments = words.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val word = obj.stringField("word")
            var startS = obj.doubleField("start")
            var endS = obj.doubleField("end")
            if (startS == null || endS == null) {
                val rate: Double = responseRate?.toDouble() ?: wavRateOrNull(req.audio)
                    ?: return@mapNotNull null
                startS = startS ?: obj.doubleField("start_sample")?.let { it / rate }
                endS = endS ?: obj.doubleField("end_sample")?.let { it / rate }
            }
            if (startS == null || endS == null) return@mapNotNull null
            AlignmentSegment(text = word, startS = startS, endS = endS)
        }
        return AlignmentResult(segments)
    }

    private fun wavRateOrNull(audio: ByteArray): Double? = try {
        WavAnalyzer().analyzeBytes(audio).rate.toDouble()
    } catch (error: IllegalArgumentException) {
        null
    }

    private fun JsonObject?.stringField(name: String): String =
        ((this?.get(name)) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject?.doubleField(name: String): Double? =
        ((this?.get(name)) as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject?.intField(name: String): Int? =
        ((this?.get(name)) as? JsonPrimitive)?.intOrNull
}
