package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One validation check of a [Script].
 *
 * Check ids (`cobertura`, `hook-ventana`, `hook-punch`, `duracion`, `cta`,
 * `on-screen`, `voz-densa`, `voz-muerta`, `oraciones`, `higiene`, `broll`,
 * `estilo`) are the legacy machine ids, kept stable for parity tooling.
 */
@Serializable
data class ScriptCheck(
    val id: String,
    val label: String,
    val ok: Boolean,
    val detail: String,
)

/**
 * The outcome of validating a [Script].
 */
@Serializable
data class ScriptValidation(
    val ok: Boolean,
    val style: String,
    val duration: Double,
    val checks: List<ScriptCheck>,
)
