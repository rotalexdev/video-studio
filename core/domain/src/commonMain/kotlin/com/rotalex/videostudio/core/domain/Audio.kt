package com.rotalex.videostudio.core.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One voice profile: how an account's text becomes speech.
 */
@Serializable
data class VoiceProfile(
    val id: String,
    val label: String,
    val provider: String? = null,
    val model: String? = null,
    val voiceRef: String? = null,
    val referenceText: String? = null,
    @SerialName("voice") val voiceId: String,
    val speed: Double,
    val wpmEst: Int,
    val language: String = "es",
    val seed: Int = 0,
    val sampleRate: Int = 24000,
)

/**
 * One cataloged model specification.
 */
@Serializable
data class ModelSpec(
    val id: String,
    val family: String = "",
    val tasks: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val variants: List<String> = emptyList(),
    val precision: String = "",
    val sizeBytes: Long = 0,
    val minRamGb: Double? = null,
    val minVramGb: Double? = null,
    val backends: List<String> = emptyList(),
    val license: String = "",
    val commercialUse: Boolean? = null,
    val voiceClone: Boolean? = null,
    val streaming: Boolean? = null,
    val defaultPackage: String? = null,
    val sourceUrl: String? = null,
    val sha256: String? = null,
)

/**
 * Constraints of a catalog role binding.
 */
@Serializable
data class RoleConstraints(
    val language: String? = null,
    val commercial: Boolean? = null,
)

/**
 * One catalog role: ordered candidate providers/models and the default.
 */
@Serializable
data class RoleBinding(
    val role: String,
    val candidates: List<String> = emptyList(),
    val constraints: RoleConstraints? = null,
    @SerialName("default") val defaultCandidate: String? = null,
)

/**
 * One configured audio provider.
 */
@Serializable
data class ProviderConfig(
    val id: String,
    val kind: String,
    val binary: String? = null,
    val baseUrl: String? = null,
    val model: String? = null,
    val voice: String? = null,
    val tokenEnv: String? = null,
    val timeoutMs: Int? = null,
    val retries: Int? = null,
    val concurrency: Int? = null,
    val priority: Int = 0,
)

/**
 * The audio model catalog: role bindings plus provider configurations.
 */
@Serializable
data class AudioCatalog(
    val version: Int = 1,
    val roles: List<RoleBinding> = emptyList(),
    val providers: List<ProviderConfig> = emptyList(),
)

/**
 * A text-to-speech request against a [VoiceProfile].
 */
@Serializable
data class TtsRequest(
    val text: String,
    val voice: VoiceProfile,
    val provider: String? = null,
    val model: String? = null,
    val speed: Double? = null,
    val seed: Int? = null,
    val format: String = "wav",
    val sampleRate: Int = 24000,
)

/**
 * The outcome of a text-to-speech request.
 */
@Serializable
data class TtsResult(
    val provider: String,
    val model: String,
    val seed: Int,
    val sha256: String,
    val durationS: Double,
    val metrics: Map<String, String> = emptyMap(),
    val audio: ByteArray = ByteArray(0),
)

/**
 * A speech-to-text request.
 */
@Serializable
data class AsrRequest(
    val audio: ByteArray,
    val language: String = "es",
    val model: String? = null,
)

/**
 * The outcome of a speech-to-text request.
 */
@Serializable
data class AsrResult(
    val text: String,
    val language: String = "es",
    val confidence: Double? = null,
)

/**
 * A text/audio alignment request.
 */
@Serializable
data class AlignRequest(
    val text: String,
    val audio: ByteArray,
    val language: String = "es",
)

/**
 * One aligned text segment.
 */
@Serializable
data class AlignmentSegment(
    val text: String,
    val startS: Double,
    val endS: Double,
)

/**
 * The outcome of an alignment request.
 */
@Serializable
data class AlignmentResult(
    val segments: List<AlignmentSegment>,
)

/**
 * The outcome of testing one voice.
 */
@Serializable
data class VoiceTestResult(
    val voiceId: String,
    val ok: Boolean,
    val detail: String,
)
