package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One publication-optimizer finding.
 *
 * Rule ids (`O0-sin-csv`, `O1-fila-malformada`, `O2-pocos-datos`,
 * `O3-hashtags`, `O4-horario`, `O5-sin-datos`) are the legacy machine
 * ids, kept stable for parity tooling. [severity] is the legacy
 * `FAIL` or `AVISO`.
 */
@Serializable
data class OptimizationFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * One account×platform group analysis with its data-driven
 * suggestions (hashtag set of the best slug, best average-retention
 * publication hour bucket).
 */
@Serializable
data class OptimizationGroup(
    val account: String,
    val platform: String,
    val rows: Int,
    val avgViews: Double,
    val avgRetention: Double,
    val bestSlug: String,
    val bestRetention: Double,
    val worstSlug: String,
    val worstRetention: Double,
    val suggestedHashtags: List<String>? = null,
    val suggestedHour: String? = null,
)

/**
 * Aggregate counts of an optimization run.
 */
@Serializable
data class OptimizationSummary(
    val rows: Int,
    val groups: Int,
    val suggestions: Int,
    val fails: Int,
    val warnings: Int,
)

/**
 * The publication-optimization outcome over `metricas.csv`.
 */
@Serializable
data class OptimizationReport(
    val summary: OptimizationSummary,
    val groups: List<OptimizationGroup>,
    val findings: List<OptimizationFinding>,
)
