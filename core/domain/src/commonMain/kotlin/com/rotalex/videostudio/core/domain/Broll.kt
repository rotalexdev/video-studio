package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One deterministic b-roll suggestion for an undefined beat.
 */
@Serializable
data class BrollSuggestion(
    val origin: String,
    val searchTerms: List<String> = emptyList(),
    val note: String = "",
    val avoid: List<String> = emptyList(),
)

/**
 * One beat row of the coverage scan.
 */
@Serializable
data class BrollBeatRow(
    val script: String,
    val beat: String,
    val role: String = "",
    val defined: Boolean,
    val currentCue: String = "",
    val durationS: Double? = null,
    val suggestion: BrollSuggestion? = null,
)

/**
 * One shopping-list group: search terms shared by several beats.
 */
@Serializable
data class BrollShoppingGroup(
    val searchTerms: String,
    val totalSeconds: Double,
    val beats: List<String> = emptyList(),
)

/**
 * The b-roll coverage outcome over a script corpus.
 */
@Serializable
data class BrollReport(
    val totalBeats: Int,
    val defined: Int,
    val coveragePct: Double,
    val pending: List<BrollBeatRow>,
    val rows: List<BrollBeatRow>,
    val shoppingList: List<BrollShoppingGroup> = emptyList(),
)
