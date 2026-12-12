package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One dub-planner finding. Rule ids (`D0-sin-datos`, `D1-plan-listo`)
 * are the legacy machine ids, kept stable for parity tooling.
 */
@Serializable
data class DubFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * The performance score of one slug from the metrics table.
 */
@Serializable
data class DubScore(
    val retProm: Double,
    val viewsProm: Double,
    val score: Double,
    val rows: Int,
)

/**
 * The dub plan of one slug: current languages and proposed ones
 * (`already-dubbed`, `proposed`, `below-threshold` or
 * `no-performance-data`).
 */
@Serializable
data class DubSlugPlan(
    val slug: String,
    val state: String,
    val retProm: Double? = null,
    val viewsProm: Double? = null,
    val score: Double? = null,
    val rows: Int? = null,
    val currentLanguages: List<String> = emptyList(),
    val proposedLanguages: List<String> = emptyList(),
)

/**
 * The dub-planner outcome over the metrics pool.
 */
@Serializable
data class DubPlanReport(
    val threshold: Double,
    val candidates: List<String>,
    val plan: List<DubSlugPlan>,
    val findings: List<DubFinding>,
)
