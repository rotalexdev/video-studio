package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One link-in-bio finding.
 *
 * Rule ids (`B1-bio-block`, `B2-bio-campo`, `B3-seed`) are the legacy
 * machine ids, kept stable for parity tooling.
 */
@Serializable
data class BioFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * One series episode as listed on a bio page.
 */
@Serializable
data class BioEpisode(
    val n: Int = 0,
    val topic: String = "",
    val slug: String? = null,
    val currentPackage: Boolean = false,
)

/**
 * The link-in-bio outcome: accounts with a generated page and the
 * findings encountered.
 */
@Serializable
data class BioReport(
    val accounts: List<String>,
    val findings: List<BioFinding>,
)
