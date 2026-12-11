package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One idea-routing finding.
 *
 * Rule ids (`E1-sin-radar`, `E2-radar-roto`, `E3-serie-rota`,
 * `E4-pool-grande`) are the legacy machine ids, kept stable for
 * parity tooling. [severity] is the legacy `FAIL` or `AVISO`.
 */
@Serializable
data class RoutingFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * One routed radar idea and its proposed destination: an existing
 * series episode (`ep`), a reinforcement of a loose official script
 * (`reinforcement`) or the new-brief pool (`pool`).
 */
@Serializable
data class RoutedIdea(
    val title: String,
    val host: String = "",
    val destinationType: String,
    val score: Double = 0.0,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val account: String? = null,
    val episodeN: Int? = null,
    val taken: Boolean = false,
    val slug: String? = null,
    val topic: String? = null,
    val note: String? = null,
)

/**
 * The idea-routing outcome over the latest radar snapshot.
 */
@Serializable
data class RoutingReport(
    val snapshot: String? = null,
    val ideas: List<RoutedIdea>,
    val epCount: Int,
    val reinforcementCount: Int,
    val poolCount: Int,
    val findings: List<RoutingFinding>,
)
