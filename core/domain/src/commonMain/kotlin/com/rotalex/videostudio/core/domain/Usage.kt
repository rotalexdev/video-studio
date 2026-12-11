package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * The measured usage stock of one package, derived entirely from disk:
 * synthesized beats and unique cache entries, audio seconds and
 * bytes, rendered frames and mp4 bytes, and the derived artifacts
 * (covers, posters, publish kits).
 */
@Serializable
data class UsagePackage(
    val slug: String,
    val beats: Int,
    val uniqueSyntheses: Int,
    val audioSeconds: Double,
    val audioBytes: Long,
    val audioFiles: Int,
    val renderFrames: Int,
    val renderBytes: Long,
    val coversBytes: Long,
    val covers: Int,
    val postersBytes: Long,
    val posters: Int,
    val publishBytes: Long,
    val publishFiles: Int,
)

/**
 * Platform-wide usage totals. Usage is informative by definition —
 * [fails] and [warnings] are always zero.
 */
@Serializable
data class UsageSummary(
    val packages: Int,
    val ttsUniqueSyntheses: Int,
    val ttsSeconds: Double,
    val ttsAudioMb: Double,
    val webQueriesPerRadar: Int,
    val webSnapshots: Int,
    val webRadarSearchesEstimated: Int,
    val webVerifierRuns: Int,
    val renderMp4s: Int,
    val renderFrames: Int,
    val renderMb: Double,
    val derivativesMb: Double,
    val platformMb: Double,
    val fails: Int = 0,
    val warnings: Int = 0,
)

/**
 * The usage outcome for a payload.
 */
@Serializable
data class UsageReport(
    val summary: UsageSummary,
    val packages: List<UsagePackage>,
)
