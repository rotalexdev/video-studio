package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One voice-fingerprint finding. Rule ids (`V1-alias-existe`,
 * `V2-huella-unica`, `V3-paquete-huella`, `V4-drift-wpm`) are the
 * legacy machine ids, kept stable for parity tooling.
 */
@Serializable
data class VoiceFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * The live-probe row of one account: calibrated vs measured
 * duration and the band verdict (`IN_BAND`, `OUT_OF_BAND`,
 * `NO_SYNTHESIS` or `ERROR`).
 */
@Serializable
data class VoiceProbeRow(
    val account: String,
    val voiceId: String = "",
    val speed: Double = 0.0,
    val calibratedS: Double = 0.0,
    val durationS: Double? = null,
    val state: String = "",
    val detail: String = "",
    val asrOverlap: Double? = null,
    val asrText: String = "",
)
