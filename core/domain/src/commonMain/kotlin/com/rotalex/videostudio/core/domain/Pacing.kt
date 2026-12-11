package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One pacing finding of a script.
 *
 * Rule ids (`P1-hook-largo`, `P2-timeline-rota`, `P3-densidad`,
 * `P4-cierre`, `P5-hook-rol`, `P2-sin-beats`, `P2-beat-largo`,
 * `P1-hook-estimado`) are the legacy machine ids, kept stable for parity
 * tooling. [severity] is the legacy `FAIL` or `AVISO`.
 */
@Serializable
data class PacingFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * The pacing analysis of one script: structural retention-risk score
 * (100 minus 10 per FAIL and 5 per AVISO, floored at 0) and risk band
 * (`low` ≥ 90, `medium` ≥ 75, otherwise `high`).
 */
@Serializable
data class PacingAnalysis(
    val slug: String,
    val account: String = "",
    val style: String = "",
    val beats: Int = 0,
    val hookWords: Int = 0,
    val hookEstimatedS: Double = 0.0,
    val plannedDurationS: Double = 0.0,
    val wpmRef: Double = 0.0,
    val score: Int = 0,
    val risk: String = "high",
    val fails: Int = 0,
    val warnings: Int = 0,
)

/**
 * Aggregate counts of a pacing run.
 */
@Serializable
data class PacingSummary(
    val scripts: Int,
    val highRisk: Int,
    val mediumRisk: Int,
    val averageScore: Double,
    val fails: Int,
    val warnings: Int,
)

/**
 * The pacing outcome for a set of scripts.
 */
@Serializable
data class PacingReport(
    val summary: PacingSummary,
    val analyses: Map<String, PacingAnalysis>,
    val findings: List<PacingFinding>,
)
