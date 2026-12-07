package com.rotalex.videostudio.core.engine.audio

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.VoiceProfile
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/**
 * Loads voice profiles from the legacy `voces.yml` shape.
 *
 * The bundled file is the legacy table shipped byte-identical as a
 * resource (z-ai voices at 24 kHz). Decoding is non-strict because the
 * legacy file carries extra sections (measurements, account mapping)
 * this loader does not consume.
 */
class VoiceProfileLoader(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun loadBundled(): List<VoiceProfile> {
        val text = javaClass.getResourceAsStream(BUNDLED_RESOURCE)?.bufferedReader()?.use { it.readText() }
            ?: error("Bundled voices resource not found: $BUNDLED_RESOURCE")
        return loadText(text)
    }

    fun load(path: Path): List<VoiceProfile> {
        require(Files.isRegularFile(path)) { "Voices file not found: $path" }
        return loadText(Files.readString(path))
    }

    fun loadText(text: String): List<VoiceProfile> {
        val file = yaml.decodeFromString(VocesFile.serializer(), text)
        return file.voces.entries.map { (id, legacy) ->
            VoiceProfile(
                id = id,
                label = legacy.label,
                provider = PROVIDER_ID,
                voiceId = legacy.zaiVoice,
                speed = legacy.speed,
                wpmEst = legacy.wpmEst,
                language = LANGUAGE,
                seed = 0,
                sampleRate = SAMPLE_RATE,
            )
        }
    }

    private companion object {
        const val BUNDLED_RESOURCE = "/voices/voces.yml"
        const val PROVIDER_ID = "zai"
        const val LANGUAGE = "es"
        const val SAMPLE_RATE = 24000
    }
}

@Serializable
private data class VocesFile(
    val voces: Map<String, LegacyVoiceFile> = emptyMap(),
)

@Serializable
private data class LegacyVoiceFile(
    val label: String = "",
    @SerialName("zai_voice") val zaiVoice: String = "",
    val speed: Double = 1.0,
    @SerialName("wpm_est") val wpmEst: Int = 0,
)
