package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One radar topic idea with its heuristic hook score and the
 * account whose query surfaced it (`(general)` for general queries).
 */
@Serializable
data class RadarTopicIdea(
    val title: String,
    val snippet: String = "",
    val url: String = "",
    val host: String = "",
    val account: String = "",
    val score: Int = 0,
)

/**
 * The topic-radar snapshot outcome for one date.
 */
@Serializable
data class RadarTopicsReport(
    val date: String,
    val searches: Int,
    val ideas: List<RadarTopicIdea> = emptyList(),
)
