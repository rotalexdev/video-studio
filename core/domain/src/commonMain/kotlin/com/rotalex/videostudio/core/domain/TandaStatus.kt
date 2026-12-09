package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One script classification of the tanda status.
 *
 * For up-to-date entries [slug] is the package folder; for pending
 * entries it is the script slug. [detail] is the English classification
 * note (sha match, historical slug match, stale sha, or no package).
 */
@Serializable
data class TandaEntry(
    val file: String,
    val slug: String,
    val detail: String,
)

/**
 * The tanda status outcome: up-to-date scripts, pending scripts, and
 * orphan package warnings.
 */
@Serializable
data class TandaStatusReport(
    val upToDate: List<TandaEntry>,
    val pending: List<TandaEntry>,
    val warnings: List<String>,
)
