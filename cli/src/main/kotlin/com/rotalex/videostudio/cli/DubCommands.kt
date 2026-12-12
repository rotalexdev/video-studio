package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.dub.DubPlanner
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** `dub` command group (T36 plan; T10 build lands as a sibling). */
class DubCommand : CliktCommand(name = "dub") {
    override fun run() = Unit
}

fun dubCommand(): DubCommand = DubCommand().subcommands(DubPlanCommand())

/**
 * `dub plan` (T36) — decides which slugs deserve a dub and into
 * which languages, from `metricas.csv` performance scores and the
 * already-dubbed set in `guiones-dub/`. Informative gate (always OK).
 */
class DubPlanCommand : CliktCommand(name = "plan") {
    private val legacy by option("--legacy").path()
    private val umbral by option("--umbral").default("P50")
        .help("Score threshold: P50, P75 or an explicit numeric minimum")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val report = DubPlanner().analyzePayload(payload, umbral)
        val alreadyDubbed = report.plan.count { it.state == "already-dubbed" }
        val proposed = report.plan.count { it.proposedLanguages.isNotEmpty() }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# dub_planner (T36) — dub planner")
            echo()
            echo(
                "Slugs: ${report.plan.size} · already dubbed: $alreadyDubbed · " +
                    "proposed: $proposed · threshold: $umbral (score >= ${report.threshold})",
            )
            echo()
            for (row in report.plan) {
                val scoreText = if (row.score != null) {
                    " · score ${row.score} (ret ${row.retProm}%, views ${row.viewsProm})"
                } else {
                    ""
                }
                echo(
                    "- **${row.slug}** (${row.state}): dubbed in " +
                        "${row.currentLanguages.ifEmpty { listOf("—") }.joinToString()} · " +
                        "proposed: ${row.proposedLanguages.ifEmpty { listOf("—") }.joinToString()}$scoreText",
                )
            }
            if (report.findings.isNotEmpty()) {
                echo()
                for (finding in report.findings) {
                    echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                }
            }
        }

        if (gate) {
            echo()
            echo("GATE dub_planner: OK (${report.findings.size} warnings)")
        }
    }
}
