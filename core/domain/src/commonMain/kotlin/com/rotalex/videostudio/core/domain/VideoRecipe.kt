package com.rotalex.videostudio.core.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One beat of a [VideoRecipe], copied from the typed script at
 * build time — never re-derived from rendered frames.
 */
@Serializable
data class RecipeBeat(
    val id: String,
    val role: String,
    @SerialName("t_in") val tIn: Double,
    @SerialName("t_out") val tOut: Double,
    @SerialName("on_screen") val onScreen: String? = null,
    @SerialName("card_params") val cardParams: Map<String, CardParamValue> = emptyMap(),
    @SerialName("continuity_key") val continuityKey: String? = null,
)

/**
 * The typed per-video recipe (idea 51): what was actually
 * published for one package, persisted beside its legacy
 * `manifest.json` as `recipe.json`. Absent source data is
 * `null`, never invented, never encoded as `0` or `""` where
 * the type allows null. Reads tolerate unknown fields so newer
 * writes stay readable by older builds.
 */
@Serializable
data class VideoRecipe(
    val schemaVersion: Int = SCHEMA_VERSION,
    val slug: String,
    val account: String,
    val style: String,
    val topic: String,
    val scriptFile: String? = null,
    val scriptSha256: String? = null,
    val hookText: String? = null,
    val durationS: Double? = null,
    val beats: List<RecipeBeat> = emptyList(),
    val voiceId: String? = null,
    val voiceWpm: Double? = null,
    val voiceSpeed: Double? = null,
    val musicTrack: String? = null,
    val musicLicense: String? = null,
    val engineVersion: String,
    val createdAt: Long,
) {
    companion object {
        const val SCHEMA_VERSION: Int = 1
    }
}
