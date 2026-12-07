package com.rotalex.videostudio.core.engine.audio

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.AudioCatalog
import com.rotalex.videostudio.core.domain.ProviderConfig
import com.rotalex.videostudio.core.domain.RoleBinding
import com.rotalex.videostudio.core.domain.RoleConstraints
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/**
 * Loads the audio model catalog (`catalog/models.yml` shape, PLAN §9.8).
 *
 * The bundled catalog ships as an engine resource; an external file in
 * the same shape can replace it.
 */
class AudioCatalogLoader(
    private val yaml: Yaml = Yaml(configuration = YamlConfiguration(encodeDefaults = true)),
) {
    fun loadBundled(): AudioCatalog {
        val text = javaClass.getResourceAsStream(BUNDLED_RESOURCE)?.bufferedReader()?.use { it.readText() }
            ?: error("Bundled catalog resource not found: $BUNDLED_RESOURCE")
        return loadText(text)
    }

    fun load(path: Path): AudioCatalog {
        require(Files.isRegularFile(path)) { "Catalog file not found: $path" }
        return loadText(Files.readString(path))
    }

    fun loadText(text: String): AudioCatalog {
        val file = yaml.decodeFromString(AudioCatalogFile.serializer(), text)
        return AudioCatalog(
            version = file.version,
            roles = file.roles.entries.map { (role, binding) ->
                RoleBinding(
                    role = role,
                    candidates = binding.candidates,
                    constraints = binding.constraints?.let { constraints ->
                        RoleConstraints(
                            language = constraints.language,
                            commercial = constraints.commercial,
                        )
                    },
                    defaultCandidate = binding.defaultCandidate,
                )
            },
            providers = file.providers.map { provider ->
                ProviderConfig(
                    id = provider.id,
                    kind = provider.kind,
                    binary = provider.binary,
                    baseUrl = provider.baseUrl,
                    model = provider.model,
                    voice = provider.voice,
                    tokenEnv = provider.tokenEnv,
                    timeoutMs = provider.timeoutMs,
                    retries = provider.retries,
                    concurrency = provider.concurrency,
                    priority = provider.priority,
                )
            },
        )
    }

    private companion object {
        const val BUNDLED_RESOURCE = "/catalog/models.yml"
    }
}

@Serializable
private data class AudioCatalogFile(
    val version: Int = 1,
    val roles: Map<String, RoleFile> = emptyMap(),
    val providers: List<ProviderFile> = emptyList(),
)

@Serializable
private data class RoleFile(
    val candidates: List<String> = emptyList(),
    val constraints: RoleConstraintsFile? = null,
    @SerialName("default") val defaultCandidate: String? = null,
)

@Serializable
private data class RoleConstraintsFile(
    val language: String? = null,
    val commercial: Boolean? = null,
)

@Serializable
private data class ProviderFile(
    val id: String,
    val kind: String,
    val binary: String? = null,
    @SerialName("base_url") val baseUrl: String? = null,
    val model: String? = null,
    val voice: String? = null,
    @SerialName("token_env") val tokenEnv: String? = null,
    @SerialName("timeout_ms") val timeoutMs: Int? = null,
    val retries: Int? = null,
    val concurrency: Int? = null,
    val priority: Int = 0,
)
