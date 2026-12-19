package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One planned frame: index, time in seconds, its beat, and the cue
 * states (on-screen card, on-screen text, and stack) for that instant.
 */
@Serializable
data class FrameSpec(
    val index: Int,
    val t: Double,
    val beatId: String,
    val onScreen: String?,
    val onText: String,
    val stack: List<String> = emptyList(),
    /** Original beat bounds in the whole video; -1 = legacy plan without them. */
    val cueStartFrame: Int = -1,
    val cueEndFrame: Int = -1,
    val cardParams: Map<String, CardParamValue> = emptyMap(),
    val continuityKey: String? = null,
)

/**
 * The deterministic frame plan of one script at 30 fps.
 */
@Serializable
data class FramePlan(
    val slug: String,
    val durationS: Double,
    val fps: Int = 30,
    val totalFrames: Int,
    val hookFrames: Int,
    val frames: List<FrameSpec>,
)

/**
 * One render chunk: a contiguous frame range rendered as one unit.
 */
@Serializable
data class FrameChunk(
    val index: Int,
    val startFrame: Int,
    val frameCount: Int,
)

/**
 * One caption cue: a timed text span belonging to a beat.
 */
@Serializable
data class CaptionCue(
    val beatId: String,
    val startS: Double,
    val endS: Double,
    val text: String,
)

/**
 * The validated outcome of one fast-compose chunk render.
 */
@Serializable
data class FastComposeResult(
    val chunkIndex: Int,
    val outputDir: String,
    val pngCount: Int,
    val width: Int,
    val height: Int,
    val files: List<String>,
)

/**
 * One assembled frame entry of `frames/index.json`.
 */
@Serializable
data class AssembledFrame(
    val frame: Int,
    val name: String,
    val sha256: String,
)

/**
 * The assembled frames index.
 */
@Serializable
data class FrameIndex(
    val frames: List<AssembledFrame>,
)

/**
 * The outcome of one ffmpeg encode (or its dry-run plan).
 */
@Serializable
data class FfmpegResult(
    val command: List<String>,
    val output: String,
    val executed: Boolean,
)

/**
 * One render QA check.
 */
@Serializable
data class RenderQaItem(
    val name: String,
    val ok: Boolean,
    val detail: String,
)

/**
 * The render QA report for one encoded MP4.
 */
@Serializable
data class RenderQaReport(
    val tool: String = "render_qa",
    val version: String = "0.1.0",
    val slug: String,
    val frames: Int,
    val durationS: Double,
    val fps: Int,
    val resolution: String,
    val videoCodec: String,
    val audioCodec: String,
    val sha256: String,
    val gate: Boolean,
    val items: List<RenderQaItem>,
    /** Non-fatal script validation warnings (additive, contract v2). */
    val warnings: List<String> = emptyList(),
)

/**
 * The full outcome of one render-video run.
 */
@Serializable
data class RenderVideoOutcome(
    val plan: FramePlan,
    val chunks: List<FrameChunk>,
    val assembled: List<AssembledFrame>,
    val encode: FfmpegResult,
    val qa: RenderQaReport,
    /** Non-fatal validation warnings collected before rendering. */
    val warnings: List<String> = emptyList(),
)

/**
 * The on-disk state of one render chunk directory.
 */
@Serializable
data class RenderChunkStatus(
    val chunk: String,
    val framesFile: Boolean,
    val pngCount: Int,
)

/**
 * The derived status of one render package: chunk sources/PNGs,
 * assembled index, MP4, and the QA report when present.
 */
@Serializable
data class RenderStatus(
    val packageDir: String,
    val state: String,
    val chunks: List<RenderChunkStatus>,
    val assembledFrames: Int?,
    val hasMp4: Boolean,
    val mp4Bytes: Long,
    val report: RenderQaReport?,
    val reportError: String?,
)
