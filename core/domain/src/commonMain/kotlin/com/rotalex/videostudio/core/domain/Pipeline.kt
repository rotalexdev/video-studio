package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One step of a pipeline plan.
 *
 * [stage] is `pre-render`, `daily`, or `weekly`; [tool] is the legacy
 * tool name; [task] is the legacy task id (`T13`…), empty for
 * `tanda_status`; [available] marks tools already ported to Kotlin.
 */
@Serializable
data class PipelineStep(
    val stage: String,
    val tool: String,
    val task: String,
    val label: String,
    val available: Boolean,
)

/**
 * A pipeline plan: the selected stages in canonical order, the account
 * count it was scoped with, and every planned step.
 */
@Serializable
data class PipelinePlanReport(
    val dryRun: Boolean,
    val stages: List<String>,
    val accounts: Int,
    val steps: List<PipelineStep>,
)

/**
 * The outcome of one executed pipeline step: `PASSED`, `FAILED` or
 * `SKIPPED` (resume/strict/unavailable), with duration and detail.
 */
@Serializable
data class PipelineStepOutcome(
    val stage: String,
    val tool: String,
    val label: String = "",
    val status: String,
    val detail: String = "",
    val durationMs: Long = 0,
)

/**
 * The outcome of one pipeline execution over the selected stages.
 */
@Serializable
data class PipelineRunReport(
    val stages: List<String>,
    val steps: List<PipelineStepOutcome>,
    val failures: Int,
)
