package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * File-backed audio cache: `<root>/<prefix>/<key>.wav` plus
 * `<key>.json` metadata, keyed by
 * `sha256(provider|model|voice|speed|seed|text|format|sampleRate)`.
 *
 * A hit is returned only when the stored bytes match the metadata
 * SHA-256; tampered or incomplete entries are misses.
 */
class AudioCache(private val root: Path) {
    fun key(req: TtsRequest): String = AudioKeys.key(req)

    fun pathFor(key: String): Path = root.resolve(key.take(2)).resolve("$key.wav")

    fun get(req: TtsRequest): ByteArray? = getResult(req)?.audio

    fun getResult(req: TtsRequest): TtsResult? {
        val key = key(req)
        val wavPath = pathFor(key)
        val metadataPath = metadataPathFor(key)
        if (!Files.isRegularFile(wavPath) || !Files.isRegularFile(metadataPath)) return null
        val metadata = try {
            Json.decodeFromString<CacheMetadata>(Files.readString(metadataPath))
        } catch (error: SerializationException) {
            return null
        }
        val bytes = Files.readAllBytes(wavPath)
        if (sha256Hex(bytes) != metadata.sha256) return null
        return TtsResult(
            provider = metadata.provider,
            model = metadata.model,
            seed = metadata.seed,
            sha256 = metadata.sha256,
            durationS = metadata.durationS,
            metrics = mapOf(
                "format" to metadata.format,
                "sampleRate" to metadata.sampleRate.toString(),
            ),
            audio = bytes,
        )
    }

    fun put(req: TtsRequest, result: TtsResult) {
        require(result.audio.isNotEmpty()) { "Cannot cache an empty audio result" }
        val key = key(req)
        val wavPath = pathFor(key)
        Files.createDirectories(wavPath.parent)
        Files.write(wavPath, result.audio)
        val metadata = CacheMetadata(
            provider = AudioKeys.provider(req),
            model = AudioKeys.model(req),
            voice = req.voice.voiceId,
            speed = AudioKeys.speed(req),
            seed = AudioKeys.seed(req),
            format = req.format,
            sampleRate = req.sampleRate,
            sha256 = result.sha256,
            durationS = result.durationS,
        )
        Files.writeString(
            metadataPathFor(key),
            Json { prettyPrint = true; encodeDefaults = true }.encodeToString(metadata),
        )
    }

    private fun metadataPathFor(key: String): Path =
        root.resolve(key.take(2)).resolve("$key.json")
}

@Serializable
private data class CacheMetadata(
    val provider: String,
    val model: String,
    val voice: String,
    val speed: Double,
    val seed: Int,
    val format: String,
    val sampleRate: Int,
    val sha256: String,
    val durationS: Double,
)
