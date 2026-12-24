package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One metrics row of `metricas.csv`.
 */
@Serializable
data class RadarMetricRow(
    val date: String = "",
    val slug: String,
    val platform: String = "",
    val views: Int = 0,
    val likes: Int = 0,
    val comments: Int = 0,
    val shares: Int = 0,
    val retentionPct: Double = 0.0,
    val source: String = "",
    /** Saves (`guardados` column); null when the CSV has no such column. */
    val guardados: Int? = null,
    /** Followers gained (`seguidores` column); null when the column is absent. */
    val seguidores: Int? = null,
)

/**
 * One slug's aggregated performance score:
 * `views * retention/100 + 4*shares + 2*comments + likes`, summed
 * over its rows.
 */
@Serializable
data class RadarSlugScore(
    val slug: String,
    val format: String,
    val account: String,
    val score: Double,
    val views: Int,
    val rows: Int,
    val avgRetentionPct: Double,
)

/**
 * One format×account combination with its total score and slugs.
 */
@Serializable
data class RadarCombo(
    val format: String,
    val account: String,
    val score: Double,
    val slugs: List<String> = emptyList(),
)

/**
 * The radar report over the metrics table.
 */
@Serializable
data class RadarReport(
    val version: Int = 1,
    val rows: Int,
    val slugs: List<RadarSlugScore>,
    val combos: List<RadarCombo>,
    val recommendations: List<String> = emptyList(),
    val note: String = "",
)
