package com.rotalex.videostudio.core.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The style bible of one account.
 *
 * Canonical YAML uses English keys. The legacy bible files keep their Spanish keys
 * (`max_palabras`, `promedio_max`, `vocab_preferido`, `vocab_evitado`,
 * `frases_prohibidas`, `cta_patrones`, `datos_con_numero`,
 * `exigir_origen_numeros`) and are mapped by the legacy importer.
 */
@Serializable
data class StyleBible(
    val account: String,
    val name: String,
    val tone: String = "",
    val treatment: String = "",
    @SerialName("max_words") val maxWords: Int = 18,
    @SerialName("average_max") val averageMax: Int = 12,
    @SerialName("preferred_vocab") val preferredVocab: List<String> = emptyList(),
    @SerialName("avoided_vocab") val avoidedVocab: List<String> = emptyList(),
    @SerialName("forbidden_phrases") val forbiddenPhrases: List<String> = emptyList(),
    @SerialName("cta_patterns") val ctaPatterns: List<String> = emptyList(),
    @SerialName("numbers_require_data") val numbersRequireData: Boolean = false,
    @SerialName("require_number_source") val requireNumberSource: Boolean = false,
    @SerialName("extra_rules") val extraRules: List<String> = emptyList(),
    val notes: String? = null,
)
