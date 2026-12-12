package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One corroborating web source of a claim.
 */
@Serializable
data class ClaimSource(
    val url: String,
    val title: String,
    val snippet: String = "",
)

/**
 * One numeric claim of a script and its verification verdict:
 * `INTERNAL` (channel's own claim), `CONFIRMED`, `DOUBTFUL` or
 * `NO_SOURCE`.
 */
@Serializable
data class ClaimVerification(
    val beat: String,
    val voice: String,
    val nums: List<String> = emptyList(),
    val state: String,
    val sources: List<ClaimSource> = emptyList(),
    val note: String = "",
)

/**
 * The verification outcome for one script.
 */
@Serializable
data class ClaimScriptReport(
    val slug: String,
    val claims: List<ClaimVerification> = emptyList(),
)
