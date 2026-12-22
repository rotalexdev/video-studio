package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.optimize.PublicationOptimizer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `optimize` (T35) — publication optimizer over `metricas.csv`:
 * per account×platform aggregates with hashtag-set and hour-bucket
 * suggestions once enough rows exist. `--gate` exits 1 on FAIL
 * findings (malformed rows or a missing CSV).
 */
class OptimizeCommand : CliktCommand(name = "optimize") {
    override fun help(context: Context): String = "Publication optimizer: hashtag/hour suggestions from metrics."

    private val legacy by option("--legacy").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val report = PublicationOptimizer().analyzePayload(payload)
        val summary = report.summary

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# optimize (T35) — publication optimizer")
            echo()
            echo(
                "Rows: ${summary.rows} · account×platform groups: ${summary.groups} · " +
                    "suggestions: ${summary.suggestions} · FAIL: ${summary.fails}",
            )
            echo()
            for (group in report.groups) {
                echo(
                    "- **${group.account}/${group.platform}** (${group.rows} rows): " +
                        "avg views ${group.avgViews} · avg retention ${group.avgRetention}% · " +
                        "best ${group.bestSlug} (${group.bestRetention}%) vs worst " +
                        "${group.worstSlug} (${group.worstRetention}%)",
                )
                group.suggestedHashtags?.let { tags ->
                    echo("  suggested hashtags (from best slug): ${tags.joinToString(", ")}")
                }
                group.suggestedHour?.let { hour ->
                    echo("  suggested publication hour bucket: $hour")
                }
            }
            if (report.findings.isNotEmpty()) {
                echo()
                for (finding in report.findings) {
                    echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                }
            }
        }

        if (gate) {
            if (summary.fails > 0) {
                echo()
                echo("GATE optimize: ${summary.fails} FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE optimize: OK (${summary.warnings} warnings)")
        }
    }
}
