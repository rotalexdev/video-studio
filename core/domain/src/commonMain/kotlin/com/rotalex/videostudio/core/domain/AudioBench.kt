package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One benchmark run: measured audio duration, wall-clock time, and
 * RTF (wall time divided by audio duration).
 */
@Serializable
data class BenchRun(
    val run: Int,
    val durationS: Double,
    val wallMs: Long,
    val rtf: Double,
)

/**
 * The outcome of benchmarking one provider/voice/text combination.
 */
@Serializable
data class BenchReport(
    val provider: String,
    val voice: String,
    val textWords: Int,
    val runs: List<BenchRun>,
    val medianRtf: Double,
    val medianDurationS: Double,
)
