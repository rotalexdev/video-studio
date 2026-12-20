package com.rotalex.videostudio.core.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One script: the timed beats a render consumes.
 *
 * Canonical YAML keys are English. The legacy script files keep their Spanish
 * keys (`estilo`, `cuenta`, `duracion`, `voz_wpm`, `voz`, `t_in`, `t_out`,
 * `on_screen`, `on_text`, `broll_cue`) and are mapped by the legacy script
 * reader in `core/engine`.
 */
@Serializable
data class Script(
    val style: String,
    val account: String = "",
    val duration: Double? = null,
    @SerialName("voice_wpm") val voiceWpm: Int? = null,
    val topic: String = "",
    val beats: List<Beat> = emptyList(),
)

/**
 * One beat of a [Script].
 */
@Serializable
data class Beat(
    val id: String = "",
    val role: String = "",
    @SerialName("t_in") val tIn: Double = 0.0,
    @SerialName("t_out") val tOut: Double = 0.0,
    @SerialName("on_screen") val onScreen: String? = null,
    val stack: List<String> = emptyList(),
    @SerialName("on_text") val onText: String = "",
    val voice: String = "",
    @SerialName("broll_cue") val brollCue: String? = null,
    val broll: Boolean? = null,
    @SerialName("card_params") val cardParams: Map<String, CardParamValue> = emptyMap(),
    @SerialName("continuity_key") val continuityKey: String? = null,
)
