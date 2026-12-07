package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * Waveform statistics of one analyzed WAV file.
 */
@Serializable
data class WavStats(
    val durationS: Double,
    val peak: Double,
    val peakDbfs: Double,
    val rmsDbfs: Double,
    val rmsFinRatio: Double,
    val tailSilencePct: Double,
    val rate: Int,
    val channels: Int,
)

/**
 * One QA finding. Severities are `FAIL`, `WARN`, and `ACCEPTED`;
 * rules keep the legacy ids (`A1-integridad`, `A2-truncado`, …).
 */
@Serializable
data class AudioQaFinding(
    val severity: String,
    val rule: String,
    val detail: String,
    val note: String? = null,
)

/**
 * Per-beat QA row: waveform stats plus word count and duration ratio.
 */
@Serializable
data class AudioBeatStats(
    val id: String,
    val durationS: Double,
    val peak: Double,
    val peakDbfs: Double,
    val rmsDbfs: Double,
    val rmsFinRatio: Double,
    val tailSilencePct: Double,
    val rate: Int,
    val channels: Int,
    val words: Int,
    val durationRatio: Double?,
)

/**
 * QA outcome for one package.
 */
@Serializable
data class AudioPackageQa(
    val pkg: String,
    val current: Boolean,
    val state: String,
    val beats: List<AudioBeatStats>,
)

/**
 * The full `qa audio` report.
 */
@Serializable
data class AudioQaReport(
    val packages: List<AudioPackageQa>,
    val findings: List<AudioQaFinding>,
    val packageCount: Int,
    val beatCount: Int,
    val fails: Int,
    val accepted: Int,
    val warnings: Int,
)
