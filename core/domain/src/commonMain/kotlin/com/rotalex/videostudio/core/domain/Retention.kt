package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One retention finding.
 *
 * Rule ids (`R0-sin-datos`, `R1-slug-roto`, `R2-drop-fuerte`,
 * `R3-formato`, `R3-vacio`) are the legacy machine ids, kept stable
 * for parity tooling. [severity] is the legacy `FAIL` or `AVISO`.
 */
@Serializable
data class RetentionFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * The retention drop of one beat: first to last percentage inside the
 * beat window. Null percentages mean the beat window had no data
 * seconds.
 */
@Serializable
data class RetentionBeat(
    val id: String = "",
    val role: String = "",
    val pctStart: Double? = null,
    val pctEnd: Double? = null,
    val dropPoints: Double? = null,
    val secondsWithData: Int = 0,
)

/**
 * The retention analysis of one published script: curve rows, final
 * retention, per-beat drops and the worst beat id.
 */
@Serializable
data class RetentionAnalysis(
    val slug: String,
    val rows: Int,
    val finalRetentionPct: Double,
    val beats: List<RetentionBeat>,
    val worstBeatId: String? = null,
)

/**
 * Aggregate counts of a retention run.
 */
@Serializable
data class RetentionSummary(
    val csvs: Int,
    val analyzed: Int,
    val fails: Int,
    val warnings: Int,
)

/**
 * The retention outcome for a set of curves.
 */
@Serializable
data class RetentionReport(
    val summary: RetentionSummary,
    val analyses: Map<String, RetentionAnalysis>,
    val findings: List<RetentionFinding>,
)
