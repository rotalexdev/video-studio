package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One live-source finding. Rule ids (`V0-sin-fuentes`, `V1-fuente-muerta`,
 * `V2-no-verificada`) are the legacy machine ids.
 */
@Serializable
data class LiveSourceFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * One claim referencing a checked source URL.
 */
@Serializable
data class SourceClaimRef(
    val slug: String,
    val beat: String,
)

/**
 * The liveness verdict of one source URL.
 */
@Serializable
data class LiveSourceResult(
    val url: String,
    val kind: String,
    val detail: String,
    val claims: List<SourceClaimRef> = emptyList(),
)

/**
 * The live-sources outcome over the verification reports.
 */
@Serializable
data class LiveSourcesReport(
    val checkedUrls: Int,
    val dead: Int,
    val alive: Int,
    val inconclusive: Int,
    val results: List<LiveSourceResult> = emptyList(),
    val findings: List<LiveSourceFinding> = emptyList(),
)

/**
 * One handled-platform check result.
 */
@Serializable
data class HandleResult(
    val account: String,
    val handle: String,
    val platform: String,
    val url: String,
    val state: String,
    val evidence: String,
)

/**
 * One handle-check finding. Rule ids (`H0-sin-bios`, `H1-sin-handle`,
 * `H2-libre`, `H3-ocupado`) are the legacy machine ids.
 */
@Serializable
data class HandleFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * The handle-check outcome.
 */
@Serializable
data class HandleReport(
    val accounts: Int,
    val queries: Int,
    val taken: Int,
    val free: Int,
    val inconclusive: Int,
    val results: List<HandleResult> = emptyList(),
    val findings: List<HandleFinding> = emptyList(),
)
