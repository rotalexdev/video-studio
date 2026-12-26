package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * Hardware/software fingerprint of one benchmark baseline
 * (strict-engine Phase 2). A baseline is only comparable under
 * the same fingerprint; a changed fingerprint means a new
 * baseline, never a regression verdict.
 */
@Serializable
data class BenchFingerprint(
    val cpuModel: String,
    val ramBytes: Long,
    /** Swap total in bytes (0 when unknown/absent); parallelism baselines require swap = 0. */
    val swapBytes: Long = 0,
    val filesystem: String,
    val kernel: String,
    val jdkVersion: String,
    val fastComposeSha256: String? = null,
    val ffmpegVersion: String,
    val encoderThreads: String,
    val maxHeapBytes: Long,
    val osName: String,
    val osArch: String,
)

/** One chunk sample of a bench run: its wall time from the Phase 1 instrumentation. */
@Serializable
data class BenchChunkSample(
    val chunkIndex: Int,
    val frameCount: Int,
    val durationMs: Long,
    val msPerFrame: Double,
    val attempts: Int,
    val pngBytes: Long,
)

/**
 * One measured repetition (warmup runs are kept, flagged, and
 * excluded from aggregates). `correctnessHash` covers every
 * assembled frame hash, so identical pixels across chunk sizes
 * and repetitions must produce the identical hash.
 */
@Serializable
data class RenderBenchRun(
    val fixtureId: String,
    val fixtureHash: String,
    val chunkSize: Int,
    val repetition: Int,
    val warmup: Boolean,
    val wallMs: Long,
    val frames: Int,
    val durationS: Double,
    val fps: Double,
    val rtf: Double,
    val stages: List<RenderStageTiming>,
    val chunks: List<BenchChunkSample>,
    val correctnessHash: String,
    val peakRssBytes: Long? = null,
    val diskBytes: Long,
    val diskBytesPerFrame: Double,
    val writeAmplification: Double,
)

/**
 * Percentiles of ms-per-frame over chunk samples of one
 * fixture+chunk-size configuration. `p99MsPerFrame` stays null
 * below [MIN_SAMPLES_FOR_P99] samples — no p99 is reported from
 * a handful of chunks.
 */
@Serializable
data class BenchPercentiles(
    val fixtureId: String,
    val chunkSize: Int,
    val samples: Int,
    val method: String = METHOD,
    val p50MsPerFrame: Double,
    val p95MsPerFrame: Double,
    val p99MsPerFrame: Double? = null,
) {
    companion object {
        const val METHOD: String = "nearest-rank"
        const val MIN_SAMPLES_FOR_P99: Int = 100
    }
}

/** Full bench report of one dispatch (schema-versioned). */
@Serializable
data class RenderBenchReport(
    val schemaVersion: Int = SCHEMA_VERSION,
    val fingerprint: BenchFingerprint,
    val protocol: String,
    val density: Int,
    val runs: List<RenderBenchRun>,
    val percentiles: List<BenchPercentiles>,
    /**
     * Correctness verdict: every repetition of the same
     * fixture+chunk-size configuration produced one identical
     * correctness hash. False fails the bench (exit 1) after the
     * report is written — evidence first, verdict in the code.
     */
    val correct: Boolean = true,
) {
    companion object {
        const val SCHEMA_VERSION: Int = 1
    }
}

/** Median aggregate of one configuration inside a committed baseline. */
@Serializable
data class BenchBaselineConfig(
    val fixtureId: String,
    val chunkSize: Int,
    val repetitions: Int,
    val medianWallMs: Double,
    val medianFps: Double,
    val medianRtf: Double,
    val p50MsPerFrame: Double,
    val p95MsPerFrame: Double,
    val p99MsPerFrame: Double? = null,
    val correctnessHash: String,
    val peakRssBytes: Long? = null,
)

/**
 * The committed baseline (strict-engine Phase 2): medians per
 * configuration under one fingerprint. Updated only by
 * deliberate PR with a visible diff — never auto-updated.
 */
@Serializable
data class RenderBenchBaseline(
    val schemaVersion: Int = SCHEMA_VERSION,
    val fingerprint: BenchFingerprint,
    val generatedBy: String,
    val configs: List<BenchBaselineConfig>,
) {
    companion object {
        const val SCHEMA_VERSION: Int = 1
    }
}
