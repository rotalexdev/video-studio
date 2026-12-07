package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.pipeline.PipelinePlanner
import java.nio.file.Path
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class PipelineCommand : CliktCommand(name = "pipeline") {
    private val legacy by option("--legacy").path()
    private val dryRun by option("--dry-run").flag()
    private val json by option("--json").flag()

    override fun run() {
        runPipelinePlan(this, listOf("pre-render", "daily"), legacy, dryRun, json)
    }
}

class PipelinePreRenderCommand : CliktCommand(name = "pre-render") {
    private val legacy by option("--legacy").path()
    private val dryRun by option("--dry-run").flag()
    private val json by option("--json").flag()

    override fun run() {
        runPipelinePlan(this, listOf("pre-render"), legacy, dryRun, json)
    }
}

class PipelineDailyCommand : CliktCommand(name = "daily") {
    private val legacy by option("--legacy").path()
    private val dryRun by option("--dry-run").flag()
    private val json by option("--json").flag()

    override fun run() {
        runPipelinePlan(this, listOf("daily"), legacy, dryRun, json)
    }
}

class PipelineWeeklyCommand : CliktCommand(name = "weekly") {
    private val legacy by option("--legacy").path()
    private val dryRun by option("--dry-run").flag()
    private val json by option("--json").flag()

    override fun run() {
        runPipelinePlan(this, listOf("weekly"), legacy, dryRun, json)
    }
}

class PipelineAllCommand : CliktCommand(name = "all") {
    private val legacy by option("--legacy").path()
    private val dryRun by option("--dry-run").flag()
    private val json by option("--json").flag()

    override fun run() {
        runPipelinePlan(this, listOf("all"), legacy, dryRun, json)
    }
}

private fun runPipelinePlan(
    command: CliktCommand,
    stages: List<String>,
    legacy: Path?,
    dryRun: Boolean,
    json: Boolean,
) {
    if (!dryRun) {
        command.echo(
            "Pipeline execution is not available yet. Use --dry-run to preview the plan; " +
                "available tools run individually: script lint, bible lint, doctor --legacy, board, status.",
        )
        throw ProgramResult(5)
    }

    val accounts = if (legacy != null) {
        PipelinePlanner.countLegacyAccounts(legacy)
    } else {
        FileAccountStore(Workspace.detect().root).list().size
    }
    val report = PipelinePlanner().buildReport(stages, accounts = accounts, dryRun = true)

    if (json) {
        command.echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
    } else {
        command.echo("Pipeline plan (dry-run)")
        for (stage in report.stages) {
            command.echo("-- ${stage.uppercase()} --")
            for (step in report.steps.filter { it.stage == stage }) {
                val task = if (step.task.isEmpty()) "" else " (${step.task})"
                val availability = if (step.available) "available" else "planned"
                command.echo("  [$availability] ${step.tool}$task — ${step.label}")
            }
        }
        val available = report.steps.count { it.available }
        val planned = report.steps.size - available
        command.echo("Result: ${report.steps.size} steps ($available available, $planned planned) · $accounts accounts")
    }

    if (accounts == 0) {
        if (!json) {
            command.echo("No accounts configured. Use `account add <id>` or `account import <file.zip>`.")
        }
        throw ProgramResult(5)
    }
}
