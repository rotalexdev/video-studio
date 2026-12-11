package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One format-fatigue finding.
 *
 * Rule ids (`F0-sin-calendario`, `F0-calendario-roto`,
 * `F1-semana-monotona`, `F2-racha`, `F3-estancamiento`,
 * `F4-rotacion-sana`) are the legacy machine ids, kept stable for
 * parity tooling. [severity] is the legacy `FAIL` or `AVISO`.
 */
@Serializable
data class FormatFatigueFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * Aggregate counts of a fatigue run.
 */
@Serializable
data class FormatFatigueSummary(
    val accounts: Int,
    val slots: Int,
    val fails: Int,
    val warnings: Int,
)

/**
 * The format-fatigue outcome over a visible calendar plan.
 */
@Serializable
data class FormatFatigueReport(
    val summary: FormatFatigueSummary,
    val findings: List<FormatFatigueFinding>,
)
