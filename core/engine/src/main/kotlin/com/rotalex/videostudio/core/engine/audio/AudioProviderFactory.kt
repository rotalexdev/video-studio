package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.VoiceProfile
import java.nio.file.Path

/**
 * Everything provider selection needs beyond the provider name.
 */
data class AudioProviderConfig(
    val family: String? = null,
    val modelPath: Path? = null,
    val backend: String = "cpu",
    val threads: Int? = null,
    val baseUrl: String? = null,
    val model: String? = null,
    val apiKey: String? = null,
)

/**
 * Resolves audio providers by name (`mock`, `zai`, `audiocpp`,
 * `audiocpp-server`, `openai`) from one config object.
 *
 * Configuration problems are [IllegalArgumentException]s carrying the
 * CLI-facing message; the binary locator is injectable for tests.
 */
class AudioProviderFactory(
    private val voices: List<VoiceProfile> = VoiceProfileLoader().loadBundled(),
    private val binaryLocator: (String, Path?) -> Path? = { name, configured ->
        BinaryLocator.locate(name, configuredPath = configured)
    },
) {
    fun createTts(name: String, config: AudioProviderConfig = AudioProviderConfig()): TtsPort =
        when (name) {
            "mock" -> MockProvider(voices)
            "zai" -> ZaiCliProvider(binary = zaiBinary())
            "audiocpp" -> audiocpp(config)
            "audiocpp-server" -> audiocppServer(config)
            "openai" -> openai(config)
            else -> throw unknown(name)
        }

    fun createAsr(name: String, config: AudioProviderConfig = AudioProviderConfig()): AsrPort =
        when (name) {
            "mock" -> throw IllegalArgumentException(
                "mock provider does not support ASR; use zai, audiocpp, audiocpp-server, or openai",
            )
            "zai" -> ZaiCliProvider(binary = zaiBinary())
            "audiocpp" -> audiocpp(config)
            "audiocpp-server" -> audiocppServer(config)
            "openai" -> openai(config)
            else -> throw unknown(name)
        }

    fun createAlign(name: String, config: AudioProviderConfig = AudioProviderConfig()): AlignmentPort =
        when (name) {
            "mock" -> MockProvider(voices)
            "audiocpp-server" -> audiocppAlign(config)
            "zai", "audiocpp", "openai" -> throw IllegalArgumentException(
                "$name provider does not support alignment; use mock or audiocpp-server",
            )
            else -> throw unknown(name)
        }

    private fun audiocppAlign(config: AudioProviderConfig): AudioCppAlignProvider {
        val modelId = config.model
            ?: throw IllegalArgumentException("--model is required for audiocpp-server")
        val baseUrl = config.baseUrl
            ?: System.getenv("AUDIOCPP_BASE_URL")
            ?: "http://127.0.0.1:8080"
        return AudioCppAlignProvider(baseUrl = baseUrl, modelId = modelId)
    }

    private fun unknown(name: String): IllegalArgumentException = IllegalArgumentException(
        "Unknown provider: $name (expected mock, zai, audiocpp, audiocpp-server, or openai)",
    )

    private fun zaiBinary(): Path = binaryLocator("z-ai", envPath("ZAI_BIN"))
        ?: throw IllegalArgumentException("z-ai binary not found on PATH or ZAI_BIN")

    private fun audiocppBinary(): Path = binaryLocator("audiocpp_cli", envPath("AUDIOCPP_CLI"))
        ?: throw IllegalArgumentException("audiocpp_cli binary not found on PATH or AUDIOCPP_CLI")

    private fun audiocpp(config: AudioProviderConfig): AudioCppCliProvider {
        val family = config.family
            ?: throw IllegalArgumentException("--family is required for audiocpp")
        val modelPath = config.modelPath
            ?: throw IllegalArgumentException("--model-path is required for audiocpp")
        return AudioCppCliProvider(
            family = family,
            modelPath = modelPath,
            binary = audiocppBinary(),
            backend = config.backend,
            threads = config.threads,
        )
    }

    private fun audiocppServer(config: AudioProviderConfig): AudioCppServerProvider {
        val modelId = config.model
            ?: throw IllegalArgumentException("--model is required for audiocpp-server")
        val baseUrl = config.baseUrl
            ?: System.getenv("AUDIOCPP_BASE_URL")
            ?: "http://127.0.0.1:8080"
        return AudioCppServerProvider(baseUrl = baseUrl, modelId = modelId)
    }

    private fun openai(config: AudioProviderConfig): OpenAiCompatibleProvider =
        OpenAiCompatibleProvider(
            baseUrl = config.baseUrl
                ?: System.getenv("OPENAI_BASE_URL")
                ?: "https://api.openai.com/v1",
            apiKey = config.apiKey,
            defaultModel = config.model,
        )

    private fun envPath(name: String): Path? = System.getenv(name)
        ?.takeIf { it.isNotBlank() }
        ?.let { Path.of(it) }
}
