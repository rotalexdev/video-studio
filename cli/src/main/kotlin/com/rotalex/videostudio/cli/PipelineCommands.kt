package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.PipelineRunReport
import com.rotalex.videostudio.core.engine.pipeline.PipelinePlanner
import com.rotalex.videostudio.core.engine.pipeline.PipelineRunner
import com.rotalex.videostudio.core.engine.pipeline.PipelineStepWiring
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Shared pipeline command surface: plan (dry-run) or execute the
 * stage DAG in-process through the same services as the individual
 * tools. Execution writes `reportes/pipeline.json` for `--resume`.
 */
abstract class BasePipelineCommand(name: String) : CliktCommand(name = name) {
    protected val legacy by option("--legacy").path()
    protected val dryRun by option("--dry-run").flag()
    protected val strict by option("--strict").flag()
    protected val resume by option("--resume").flag()
    protected val silent by option("--silent").flag()
    protected val gate by option("--gate").flag()
    protected val json by option("--json").flag()

    protected abstract fun stages(): List<String>

    override fun run() {
        val stageList = stages()
        val legacyPath = legacy
        val payload = legacyPath ?: Workspace.detect().root
        val accounts = if (legacyPath != null) {
            PipelinePlanner.countLegacyAccounts(legacyPath)
        } else {
            FileAccountStore(Workspace.detect().root).list().size
        }

        if (dryRun) {
            printPlan(stageList, accounts)
            if (accounts == 0) {
                if (!json) {
                    echo("No accounts configured. Use `account add <id>` or `account import <file.zip>`.")
                }
                throw ProgramResult(5)
            }
            return
        }

        if (accounts == 0) {
            echo("No accounts configured. Use `account add <id>` or `account import <file.zip>`.")
            throw ProgramResult(5)
        }

        val executors = PipelineStepWiring.build(payload, FileAccountStore(Workspace.detect().root), legacyPath)
        val resumeTools = if (resume) {
            PipelineStepWiring.readResumeTools(payload)
        } else {
            emptySet()
        }
        val report = PipelineRunner(executors).run(stageList, strict = strict, resumePassedTools = resumeTools)
        PipelineStepWiring.writeReport(payload, report)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            printExecution(report)
        }
        if (report.failures > 0) throw ProgramResult(1)
    }

    private fun printPlan(stageList: List<String>, accounts: Int) {
        val planReport = PipelinePlanner().buildReport(stageList, accounts = accounts, dryRun = true)
        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(planReport))
            return
        }
        echo("Pipeline plan (dry-run)")
        for (stage in planReport.stages) {
            echo("-- ${stage.uppercase()} --")
            for (step in planReport.steps.filter { it.stage == stage }) {
                val task = if (step.task.isEmpty()) "" else " (${step.task})"
                val availability = if (step.available) "available" else "planned"
                echo("  [$availability] ${step.tool}$task — ${step.label}")
            }
        }
        val available = planReport.steps.count { it.available }
        val planned = planReport.steps.size - available
        echo("Result: ${planReport.steps.size} steps ($available available, $planned planned) · $accounts accounts")
    }

    private fun printExecution(report: PipelineRunReport) {
        if (!silent) {
            echo("== PIPELINE ==")
            for (stage in report.stages) {
                echo("-- ${stage.uppercase()} --")
                for (step in report.steps.filter { it.stage == stage }) {
                    val seconds = step.durationMs / 1000.0
                    val marker = if (step.status == "PASSED") "OK" else step.status
                    val detail = if (step.detail.isNotBlank()) " · ${step.detail.take(80)}" else ""
                    echo("  [$marker] ${step.label} (${formatSeconds(seconds)}s)$detail")
                }
            }
        }
        val totalSeconds = report.steps.sumOf { it.durationMs } / 1000.0
        val state = if (report.failures == 0) "ALL GREEN" else "${report.failures} STEP(S) IN FAIL"
        echo()
        echo("== PIPELINE: $state · ${report.steps.size} steps · ${formatSeconds(totalSeconds)}s ==")
    }

    private fun formatSeconds(seconds: Double): String {
        val scaled = kotlin.math.round(seconds * 10).toInt()
        return "${scaled / 10}.${scaled % 10}"
    }
}

class PipelineCommand : BasePipelineCommand(name = "pipeline") {
    override fun help(context: Context): String = "Pipeline plan over pre-render, daily and weekly stages."

    override fun stages(): List<String> = listOf("pre-render", "daily")
}

class PipelinePreRenderCommand : BasePipelineCommand(name = "pre-render") {
    override fun help(context: Context): String = "Pre-render stage plan (dry-run)."

    override fun stages(): List<String> = listOf("pre-render")
}

class PipelineDailyCommand : BasePipelineCommand(name = "daily") {
    override fun help(context: Context): String = "Daily stage plan (dry-run)."

    override fun stages(): List<String> = listOf("daily")
}

class PipelineWeeklyCommand : BasePipelineCommand(name = "weekly") {
    override fun help(context: Context): String = "Weekly stage plan (dry-run)."

    override fun stages(): List<String> = listOf("weekly")
}

class PipelineAllCommand : BasePipelineCommand(name = "all") {
    override fun help(context: Context): String = "All stages plan (dry-run)."

    override fun stages(): List<String> = listOf("all")
}
