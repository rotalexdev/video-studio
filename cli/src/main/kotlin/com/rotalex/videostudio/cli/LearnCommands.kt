package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.learn.DecisionRulesLoader
import com.rotalex.videostudio.core.engine.learn.LearnLoop
import com.rotalex.videostudio.core.engine.learn.LearnReport
import com.rotalex.videostudio.core.engine.learn.LearnRulesException
import com.rotalex.videostudio.core.engine.radar.MetricsRadar
import com.rotalex.videostudio.core.engine.recipe.RecipeCorruptException
import com.rotalex.videostudio.core.engine.recipe.RecipeStore
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

private const val LEARN_EXIT_ERROR: Int = 5

class LearnCommand : CliktCommand(name = "learn") {
    override fun help(context: Context): String = "Script-metrics loop: verdicts and hook proposals."

    override fun run() = Unit
}

/**
 * `learn evaluate` — joins stored recipes to platform metrics,
 * applies the workspace decision rules and writes hook
 * proposals to `fabrica-guiones/propuestas-hooks.json` for
 * human review. Nothing is applied: scripts and bibles are
 * never edited by the loop. `--gate` exits 1 with no proposals.
 */
class LearnEvaluateCommand(
    private val workspaceRoot: () -> Path = { Workspace.detect().root },
) : CliktCommand(name = "evaluate") {
    override fun help(context: Context): String = "Evaluate recipes against metrics; --gate exits 1 without proposals."

    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = workspaceRoot()
        val report =
            try {
                evaluateWorkspace(payload)
            } catch (error: LearnRulesException) {
                echo(error.message)
                throw ProgramResult(LEARN_EXIT_ERROR)
            } catch (error: RecipeCorruptException) {
                echo(error.message)
                throw ProgramResult(LEARN_EXIT_ERROR)
            }
        if (json) {
            echo(prettyJson().encodeToString(report))
        } else {
            echo(
                "recipes: ${report.recipes.size} · proposals: ${report.proposals.size} · " +
                    "comparisons: ${report.comparisons.size}",
            )
            report.proposals.forEach { proposal ->
                echo("proposal ${proposal.account}/${proposal.slug}: ${proposal.hookText}")
            }
            echo("[ok] proposals written to fabrica-guiones/propuestas-hooks.json (applied: false)")
        }
        if (gate && report.proposals.isEmpty()) {
            throw ProgramResult(1)
        }
    }

    private fun evaluateWorkspace(payload: Path): LearnReport {
        val fabrica = payload.resolve("fabrica-guiones")
        val rules = DecisionRulesLoader.load(payload)
        val recipes = RecipeStore(fabrica.resolve("salidas")).listAll()
        val csvFile = fabrica.resolve("metricas").resolve("metricas.csv")
        if (!Files.isRegularFile(csvFile)) {
            echo("[no data] $csvFile does not exist — run first: video-studio radar metrics --init")
            throw ProgramResult(LEARN_EXIT_ERROR)
        }
        val rows = MetricsRadar().parseRows(Files.readString(csvFile))
        if (rows.isEmpty()) {
            echo(
                "[no data] $csvFile has no loaded rows yet — export the platform metrics " +
                    "and fill the template",
            )
            throw ProgramResult(LEARN_EXIT_ERROR)
        }
        val report = LearnLoop.evaluate(recipes, rows, rules)
        writeProposals(fabrica, report)
        return report
    }

    private fun writeProposals(
        fabrica: Path,
        report: LearnReport,
    ) {
        Files.createDirectories(fabrica)
        val target = fabrica.resolve("propuestas-hooks.json")
        Files.writeString(target, prettyJson().encodeToString(report.proposals) + "\n")
    }

    private fun prettyJson() =
        Json {
            prettyPrint = true
            encodeDefaults = true
        }
}
