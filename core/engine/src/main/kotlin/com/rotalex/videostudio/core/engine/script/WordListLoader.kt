package com.rotalex.videostudio.core.engine.script

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.WordEntry
import com.rotalex.videostudio.core.domain.WordList
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/**
 * Loads the conservative word list.
 *
 * The bundled list is the legacy `palabras_prohibidas.yml`, shipped
 * byte-identical as a resource. An external file in the same shape
 * (`categorias` with `severidad`/`entradas`, plus
 * `permitidas_por_cuenta`) can replace it. Terms are normalized for
 * matching; replacements and category names stay verbatim.
 *
 * Decoding is non-strict: four bundled entries carry unquoted commas
 * inside flow mappings, which the legacy YAML loader also reads as an
 * extra key with a truncated replacement. Ignoring unknown keys keeps
 * those entries loading with the same values the legacy produces.
 */
class WordListLoader(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun loadBundled(): WordList {
        val text = javaClass.getResourceAsStream(BUNDLED_RESOURCE)?.bufferedReader()?.use { it.readText() }
            ?: error("Bundled word list resource not found: $BUNDLED_RESOURCE")
        return loadText(text)
    }

    fun load(path: Path): WordList {
        require(Files.isRegularFile(path)) { "Word list not found: $path" }
        return loadText(Files.readString(path))
    }

    fun loadText(text: String): WordList {
        val file = yaml.decodeFromString(WordListFile.serializer(), text)
        val entries = file.categories.flatMap { (category, block) ->
            block.entradas.map { entry ->
                WordEntry(
                    category = category,
                    severity = if (block.severity == "bloqueante") "blocking" else "soft",
                    term = normalizeLegacyText(entry.term),
                    replacement = entry.replacement,
                )
            }
        }
        return WordList(
            entries = entries,
            whitelistByAccount = file.whitelistByAccount,
        )
    }

    private companion object {
        const val BUNDLED_RESOURCE = "/wordlist/palabras-prohibidas.yml"
    }
}

@Serializable
private data class WordListFile(
    val version: Int? = null,
    @SerialName("categorias") val categories: Map<String, WordCategoryFile>,
    @SerialName("permitidas_por_cuenta") val whitelistByAccount: Map<String, List<String>> = emptyMap(),
)

@Serializable
private data class WordCategoryFile(
    val severidad: String? = null,
    val nota: String? = null,
    val entradas: List<WordEntryFile> = emptyList(),
) {
    val severity: String? get() = severidad
}

@Serializable
private data class WordEntryFile(
    val t: String,
    val r: String = "",
) {
    val term: String get() = t
    val replacement: String get() = r
}
