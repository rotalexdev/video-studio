package com.rotalex.videostudio.core.engine.pipeline

import com.rotalex.videostudio.core.domain.PipelineRunReport
import com.rotalex.videostudio.core.domain.PipelineStep
import com.rotalex.videostudio.core.domain.PipelineStepOutcome

/** The verdict of one executed pipeline step. */
data class StepVerdict(
    val passed: Boolean,
    val detail: String = "",
)

/** Executes one pipeline step (tool name) and returns its verdict. */
fun interface PipelineStepExecutor {
    fun execute(tool: String): StepVerdict
}

/**
 * One step-boundary notification from [PipelineRunner]: fired
 * before a step runs ([outcome] null) and after it completes
 * ([outcome] present), with the zero-based [index] over [total]
 * planned steps. Throwing from the hook aborts the run before
 * any further step executes (used by the server to honour job
 * cancellation between steps); executor failures never reach it.
 */
data class PipelineStepEvent(
    val index: Int,
    val total: Int,
    val stage: String,
    val tool: String,
    val outcome: PipelineStepOutcome? = null,
)

/**
 * Pipeline runner: executes the planner DAG in canonical stage
 * order through injected per-tool executors. Semantics mirror the
 * legacy runner plus the PLAN additions: `--strict` stops at the
 * first failure (remaining steps SKIPPED), `--resume` skips tools
 * that passed in the previous run, missing executors stay SKIPPED
 * (never silently dropped), and executor exceptions become FAILED
 * steps with the exception message instead of aborting the run.
 */
class PipelineRunner(
    private val executors: Map<String, PipelineStepExecutor>,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    fun run(
        stages: Collection<String>,
        strict: Boolean = false,
        resumePassedTools: Set<String> = emptySet(),
        stepHook: ((PipelineStepEvent) -> Unit)? = null,
    ): PipelineRunReport {
        val report = PipelinePlanner().buildReport(stages, accounts = 0, dryRun = false)
        val outcomes = mutableListOf<PipelineStepOutcome>()
        var stopped = false
        report.steps.forEachIndexed { index, step ->
            stepHook?.invoke(
                PipelineStepEvent(
                    index = index,
                    total = report.steps.size,
                    stage = step.stage,
                    tool = step.tool,
                ),
            )
            val outcome = executeStep(step, resumePassedTools, stopped)
            outcomes += outcome
            stepHook?.invoke(
                PipelineStepEvent(
                    index = index,
                    total = report.steps.size,
                    stage = step.stage,
                    tool = step.tool,
                    outcome = outcome,
                ),
            )
            if (strict && outcome.status == "FAILED") stopped = true
        }
        return PipelineRunReport(
            stages = report.stages,
            steps = outcomes,
            failures = outcomes.count { it.status == "FAILED" },
        )
    }

    private fun executeStep(
        step: PipelineStep,
        resumePassedTools: Set<String>,
        stopped: Boolean,
    ): PipelineStepOutcome {
        fun outcome(
            status: String,
            detail: String,
            durationMs: Long = 0,
        ) = PipelineStepOutcome(
            stage = step.stage,
            tool = step.tool,
            label = step.label,
            status = status,
            detail = detail,
            durationMs = durationMs,
        )
        if (stopped) return outcome("SKIPPED", "strict stop after a failed step")
        if (step.tool in resumePassedTools) return outcome("SKIPPED", "resumed: passed in the previous run")
        val executor =
            executors[step.tool]
                ?: return outcome("SKIPPED", "no executor registered")
        val started = clock()
        return try {
            val verdict = executor.execute(step.tool)
            outcome(
                status = if (verdict.passed) "PASSED" else "FAILED",
                detail = verdict.detail,
                durationMs = clock() - started,
            )
        } catch (error: Exception) {
            outcome("FAILED", error.message ?: error.toString(), clock() - started)
        }
    }
}
