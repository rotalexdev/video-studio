package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One cross-account adaptation finding.
 *
 * Rule ids (`A1-bloqueante`, `A2-sin-cta`, `A3-revision-pendiente`)
 * are the legacy machine ids, kept stable for parity tooling.
 * [severity] is the legacy `FAIL` or `AVISO`.
 */
@Serializable
data class AdaptationFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * The destination-bible review of one beat voice text.
 */
@Serializable
data class BeatReview(
    val beatId: String,
    val flags: List<String> = emptyList(),
    val blockingTerms: List<String> = emptyList(),
    val avoidedVocab: List<String> = emptyList(),
    val forbiddenPhrases: List<String> = emptyList(),
)

/**
 * Feasibility of adapting one origin script to one destination
 * account: beats needing review and the destination CTA verdict
 * (`clean`, `needs-review` or `no-cta-in-vault`).
 */
@Serializable
data class AdaptationFeasibility(
    val origin: String,
    val originAccount: String,
    val destination: String,
    val beats: Int,
    val beatsToReview: Int,
    val destinationCtaAvailable: Boolean,
    val destinationCtaText: String = "",
    val verdict: String,
)

/**
 * Aggregate counts of an adaptation run.
 */
@Serializable
data class AdaptationSummary(
    val pairs: Int,
    val clean: Int,
    val needsReview: Int,
    val written: Int,
    val fails: Int,
    val warnings: Int,
)

/**
 * The cross-account adaptation outcome.
 */
@Serializable
data class AdaptationReport(
    val summary: AdaptationSummary,
    val feasibility: List<AdaptationFeasibility>,
    val writtenFiles: List<String>,
    val findings: List<AdaptationFinding>,
)
