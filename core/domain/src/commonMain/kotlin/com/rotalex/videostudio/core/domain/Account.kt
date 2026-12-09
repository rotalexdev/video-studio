package com.rotalex.videostudio.core.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One content account.
 *
 * Canonical YAML uses English keys. Legacy Spanish keys (`voz`, `receta`,
 * `banda`, `publicacion`) stay in the read-only import sources and are mapped
 * by the legacy importer.
 */
@Serializable
data class Account(
    val id: String,
    val label: String,
    val seed: String,
    val variant: String,
    val personality: String? = null,
    @SerialName("voice") val voiceId: String,
    val recipe: Recipe = Recipe(),
    val band: Band = Band(),
    val publication: Publication? = null,
    val status: AccountStatus = AccountStatus.ACTIVE,
)

@Serializable
data class Recipe(
    val name: String = "default",
    val theme: RecipeTheme = RecipeTheme(),
    val retiming: Retiming = Retiming(),
    val stacking: List<Stacking> = emptyList(),
)

@Serializable
data class RecipeTheme(
    val contrast: Int = 0,
    val dark: Boolean = false,
)

@Serializable
data class Retiming(
    @SerialName("gap_s") val gapS: Double = 0.33,
    @SerialName("hook_plus_s") val hookPlusS: Double = 0.6,
    @SerialName("cta_plus_s") val ctaPlusS: Double = 0.9,
)

@Serializable
data class Stacking(
    val target: String,
    val card: String,
    val params: Map<String, String> = emptyMap(),
)

@Serializable
data class Band(
    val style: String = "percusion",
    @SerialName("gain_db") val gainDb: Double = -18.0,
    @SerialName("duck_db") val duckDb: Double = -4.0,
    @SerialName("sfx_db") val sfxDb: Double = -12.0,
    val sfx: List<String> = listOf("hook", "cta"),
)

@Serializable
data class Publication(
    val schedule: String,
    @SerialName("caption_tone") val captionTone: String,
    val hashtags: List<String> = emptyList(),
)

@Serializable
enum class AccountStatus {
    @SerialName("active")
    ACTIVE,

    @SerialName("paused")
    PAUSED,

    @SerialName("archived")
    ARCHIVED,
}
