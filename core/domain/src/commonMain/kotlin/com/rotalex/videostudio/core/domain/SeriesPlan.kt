package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One series-plan finding.
 *
 * Rule ids (`G1-numeracion`, `G2-paquete-vigente`, `G3-guion-existe`,
 * `G4-colision-tema`, `G5-serie-con-eps`) are the legacy machine ids,
 * kept stable for parity tooling. [severity] is `FAIL` or `AVISO`.
 */
@Serializable
data class SeriesFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * One episode of the plan with its derived state: `brief` (topic only),
 * `script` (script file exists), `package` (sha-current package),
 * `published` (flagged published with current package) or
 * `published-no-package` (flagged published without one).
 */
@Serializable
data class SeriesEpisodePlan(
    val n: Int,
    val topic: String = "",
    val slug: String? = null,
    val state: String,
)

/**
 * One series block of the plan.
 */
@Serializable
data class SeriesPlanEntry(
    val account: String,
    val name: String = "",
    val file: String,
    val premise: String = "",
    val episodes: List<SeriesEpisodePlan>,
    val nextEpisode: Int? = null,
)

/**
 * The series plan outcome for a payload.
 */
@Serializable
data class SeriesPlanReport(
    val series: List<SeriesPlanEntry>,
    val findings: List<SeriesFinding>,
)

/**
 * One match of a new script topic against a series episode
 * (content-token overlap coefficient, first set as denominator).
 */
@Serializable
data class SeriesMatch(
    val seriesName: String = "",
    val account: String = "",
    val episodeN: Int,
    val overlap: Double,
)
