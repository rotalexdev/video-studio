package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.manual.ManualGenerator
import com.rotalex.videostudio.core.engine.manual.ManualPipelineStep
import com.rotalex.videostudio.core.engine.pipeline.PipelinePlanner
import java.nio.file.Files
import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `manual` (T44) — regenerates the operations manual from the live
 * command tree and the real pipeline planner order. `--write`
 * persists it to `fabrica-guiones/manual/OPERACION.md`; `--gate`
 * exits 1 when any tool lacks a gate or a summary (M1/M2).
 */
class ManualCommand : CliktCommand(name = "manual") {
    override fun help(context: Context): String = "This regenerating operations manual (T44)."

    private val legacy by option("--legacy").path()
    private val write by option("--write").flag()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val generator = ManualGenerator()
        val tools = ManualInventory.build(videoStudioRoot())
        val report = generator.report(tools)
        val summary = report.summary

        val pipelineSteps = PipelinePlanner()
            .buildReport(listOf("pre-render", "daily", "weekly"), accounts = 0, dryRun = true)
            .steps
            .map { step ->
                ManualPipelineStep(stage = step.stage, tool = step.tool, label = step.label)
            }
        val manualText = generator.buildManual(tools, pipelineSteps, LocalDate.now().toString())

        if (write) {
            val manualDir = payload.resolve("fabrica-guiones").resolve("manual")
            Files.createDirectories(manualDir)
            val written = manualDir.resolve("OPERACION.md")
            Files.writeString(written, manualText)
            echo("manual: $written")
        }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# manual (T44) — operations manual")
            echo()
            echo(
                "Tools: ${summary.tools} · with gate: ${summary.withGate} · " +
                    "FAIL: ${summary.fails} · AVISO: ${summary.warnings}",
            )
            echo()
            for (finding in report.findings) {
                echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
            }
            if (!write) {
                echo("(run with --write to persist fabrica-guiones/manual/OPERACION.md)")
            }
        }

        if (gate && summary.fails > 0) {
            echo()
            echo("GATE manual: ${summary.fails} FAIL")
            throw ProgramResult(1)
        }
        if (gate) {
            echo()
            echo("GATE manual: OK (manual regenerated with ${summary.tools} tools)")
        }
    }
}
