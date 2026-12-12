package com.rotalex.videostudio.core.engine.dub

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.Script
import kotlin.math.max
import kotlin.math.round
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** Raised when a dub texts file or base script cannot be assembled. */
class DubBuildException(message: String) : Exception(message)

/**
 * One translated beat text of a dub texts file.
 */
data class DubBeatText(
    val role: String? = null,
    val onText: String,
    val voice: String,
)

/**
 * The parsed dub texts file: target language, base script file name,
 * translated topic and per-beat texts.
 */
data class DubTexts(
    val language: String,
    val baseScript: String,
    val topic: String,
    val beats: Map<String, DubBeatText>,
)

/**
 * Dub builder (legacy T10 foundation): assembles the translated
 * script YAML from a base script and a human-revised translation
 * JSON. It does NOT translate: the texts file carries the reviewed
 * translation per beat. The output keeps base structure and timing,
 * declares the `dub:` block with the base sha256 and a pending-voice
 * flag, and warns about on_text/voice overflow risks.
 */
class DubBuilder(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    /**
     * Parses a dub texts JSON. Malformed JSON or missing required
     * fields raise [DubBuildException] with legacy-style messages.
     */
    fun parseTexts(jsonText: String): DubTexts {
        val root = runCatching {
            Json.parseToJsonElement(jsonText).jsonObject
        }.getOrNull() ?: throw DubBuildException("texts file is not valid JSON")
        fun required(field: String): String =
            ((root[field]) as? JsonPrimitive)?.contentOrNull
                ?: throw DubBuildException("texts file misses \"$field\"")
        val beatsObject = root["beats"] as? JsonObject
            ?: throw DubBuildException("texts file misses \"beats\"")
        val beats = beatsObject.mapValues { (id, value) ->
            val beat = value as? JsonObject
                ?: throw DubBuildException("beat $id is not an object")
            DubBeatText(
                role = ((beat["rol"]) as? JsonPrimitive)?.contentOrNull,
                onText = ((beat["on_text"]) as? JsonPrimitive)?.contentOrNull
                    ?: throw DubBuildException("beat $id misses \"on_text\""),
                voice = ((beat["voz"]) as? JsonPrimitive)?.contentOrNull
                    ?: throw DubBuildException("beat $id misses \"voz\""),
            )
        }
        return DubTexts(
            language = required("idioma"),
            baseScript = required("base_guion"),
            topic = required("tema"),
            beats = beats,
        )
    }

    /**
     * Assembles the dub script YAML (without the header comment) and
     * the overflow warnings, in base beat order.
     */
    fun assemble(
        base: Script,
        baseSha256: String,
        texts: DubTexts,
    ): Pair<String, List<String>> {
        val baseIds = base.beats.map { it.id }
        val missing = baseIds.filter { it !in texts.beats }.sorted()
        val extra = texts.beats.keys.filter { it !in baseIds }.sorted()
        if (missing.isNotEmpty()) {
            throw DubBuildException("missing beats in the translation: $missing")
        }
        if (extra.isNotEmpty()) {
            throw DubBuildException("unknown beats in the translation: $extra")
        }

        val warnings = mutableListOf<String>()
        val beats = base.beats.map { beat ->
            val translated = texts.beats.getValue(beat.id)
            val baseOnText = beat.onText
            if (baseOnText.isNotEmpty() && translated.onText.length > baseOnText.length * 1.2) {
                val pct = round((translated.onText.length.toDouble() / baseOnText.length - 1) * 100).toInt()
                warnings += "${beat.id}: on_text ${translated.onText.length} chars vs " +
                    "base ${baseOnText.length} (+$pct%) — review the card"
            }
            if (translated.voice.length > beat.voice.length * 1.35) {
                val pct = round(
                    (translated.voice.length.toDouble() / max(1, beat.voice.length) - 1) * 100,
                ).toInt()
                warnings += "${beat.id}: voice ${translated.voice.length} chars vs " +
                    "base ${beat.voice.length} (+$pct%) — TTS may overflow the window"
            }
            LegacyBeatWrite(
                id = beat.id,
                rol = translated.role?.takeIf { it.isNotBlank() } ?: beat.role,
                tIn = beat.tIn,
                tOut = beat.tOut,
                onScreen = beat.onScreen,
                onText = translated.onText,
                voz = translated.voice,
                brollCue = beat.brollCue?.takeIf { it.isNotBlank() },
            )
        }

        val file = LegacyDubWrite(
            estilo = base.style,
            cuenta = base.account,
            duracion = base.duration,
            vozWpm = base.voiceWpm ?: DEFAULT_VOICE_WPM,
            tema = texts.topic,
            beats = beats,
            dub = LegacyDubBlock(
                idioma = texts.language,
                baseGuion = texts.baseScript,
                baseSha256 = baseSha256,
                pendienteVoz = true,
                nota = "target-language voice unverified — run the dub probe before exporting",
            ),
        )
        val header = "# DUB script — generated by video-studio dub build (T10): translated text, base structure\n" +
            "# and timing intact. NOT in the daily batch (it lives in guiones-dub/).\n"
        return (header + yaml.encodeToString(file)) to warnings
    }

    /** Output file name: `<base stem>-dub<lang without dash>.yaml`. */
    fun outputFileName(baseScriptFileName: String, language: String): String {
        val stem = baseScriptFileName.removeSuffix(".yaml")
        return "$stem-dub${language.lowercase().replace("-", "")}.yaml"
    }

    @Serializable
    private data class LegacyDubWrite(
        val estilo: String,
        val cuenta: String = "",
        val duracion: Double? = null,
        @SerialName("voz_wpm") val vozWpm: Int = DEFAULT_VOICE_WPM,
        val tema: String = "",
        val beats: List<LegacyBeatWrite> = emptyList(),
        val dub: LegacyDubBlock,
    )

    @Serializable
    private data class LegacyBeatWrite(
        val id: String = "",
        val rol: String = "",
        @SerialName("t_in") val tIn: Double = 0.0,
        @SerialName("t_out") val tOut: Double = 0.0,
        @SerialName("on_screen") val onScreen: String? = null,
        @SerialName("on_text") val onText: String = "",
        val voz: String = "",
        @SerialName("broll_cue") val brollCue: String? = null,
    )

    @Serializable
    private data class LegacyDubBlock(
        val idioma: String,
        @SerialName("base_guion") val baseGuion: String,
        @SerialName("base_sha256") val baseSha256: String,
        @SerialName("pendiente_voz") val pendienteVoz: Boolean = true,
        val nota: String,
    )

    companion object {
        const val DEFAULT_VOICE_WPM = 155
    }
}
