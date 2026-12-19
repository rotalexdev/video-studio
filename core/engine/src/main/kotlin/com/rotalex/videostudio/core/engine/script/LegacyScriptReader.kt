package com.rotalex.videostudio.core.engine.script

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.PolymorphismStyle
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/**
 * Reads a legacy script file in the §9.4 shape and maps it to the canonical
 * domain [Script].
 *
 * The legacy files keep their Spanish keys (`estilo`, `cuenta`, `duracion`,
 * `voz_wpm`, `tema`, `rol`, `t_in`, `t_out`, `on_screen`, `on_text`, `voz`,
 * `broll_cue`) and are never modified. Extra per-beat fields the validator
 * does not consume stay in the source files.
 */
class LegacyScriptReader(
    private val yaml: Yaml =
        Yaml(
            configuration =
                YamlConfiguration(
                    encodeDefaults = true,
                    polymorphismStyle = PolymorphismStyle.Property,
                ),
        ),
) {
    fun read(path: Path): Script {
        require(Files.isRegularFile(path)) { "Script file not found: $path" }
        return readText(Files.readString(path))
    }

    fun readText(text: String): Script {
        val legacy = yaml.decodeFromString(LegacyScriptFile.serializer(), text)
        return Script(
            style = legacy.estilo,
            account = legacy.cuenta,
            duration = legacy.duracion,
            voiceWpm = legacy.vozWpm,
            topic = legacy.tema,
            beats =
                legacy.beats.map { beat ->
                    Beat(
                        id = beat.id,
                        role = beat.rol,
                        tIn = beat.tIn,
                        tOut = beat.tOut,
                        onScreen = beat.onScreen,
                        stack = beat.stack,
                        onText = beat.onText,
                        voice = beat.voz,
                        brollCue = beat.brollCue,
                        broll = beat.broll,
                        cardParams = beat.cardParams,
                        continuityKey = beat.continuityKey,
                    )
                },
        )
    }
}

@Serializable
private data class LegacyScriptFile(
    val estilo: String,
    val cuenta: String = "",
    val duracion: Double? = null,
    @kotlinx.serialization.SerialName("voz_wpm") val vozWpm: Int? = null,
    val tema: String = "",
    val beats: List<LegacyBeatFile> = emptyList(),
)

@Serializable
private data class LegacyBeatFile(
    val id: String = "",
    val rol: String = "",
    @kotlinx.serialization.SerialName("t_in") val tIn: Double = 0.0,
    @kotlinx.serialization.SerialName("t_out") val tOut: Double = 0.0,
    @kotlinx.serialization.SerialName("on_screen") val onScreen: String? = null,
    val stack: List<String> = emptyList(),
    @kotlinx.serialization.SerialName("on_text") val onText: String = "",
    val voz: String = "",
    @kotlinx.serialization.SerialName("broll_cue") val brollCue: String? = null,
    val broll: Boolean? = null,
    @kotlinx.serialization.SerialName("card_params")
    val cardParams: Map<String, com.rotalex.videostudio.core.domain.CardParamValue> = emptyMap(),
    @kotlinx.serialization.SerialName("continuity_key") val continuityKey: String? = null,
)
