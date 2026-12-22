package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.pacing.PacingAnalyzer
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `pacing` (T39) — pre-render retention-risk analysis over the script
 * corpus at `<payload>/fabrica-guiones/guiones/guion*.yaml`, with the
 * per-account reference wpm derived from the current packages.
 * `--gate` exits 1 when any FAIL finding exists.
 */
class PacingCommand : CliktCommand(name = "pacing") {
    override fun help(context: Context): String = "Pre-render retention-risk analysis, rules P1-P5 (T39)."

    private val legacy by option("--legacy").path()
    private val slug by option("--slug")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val guionesDir = payload.resolve("fabrica-guiones").resolve("guiones")
        if (!Files.isDirectory(guionesDir)) {
            echo("Scripts directory not found: $guionesDir")
            throw ProgramResult(5)
        }
        val files = Files.list(guionesDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                .sorted()
                .toList()
        }
        val reader = LegacyScriptReader()
        val scripts = try {
            files.map { file ->
                BibleLintService.slugOf(file.fileName.toString()) to reader.read(file)
            }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val selected = if (slug == null) {
            scripts
        } else {
            scripts.filter { it.first == slug }
        }

        val store = FileAccountStore(Workspace.detect().root)
        val report = PacingAnalyzer(store).analyzeAll(
            selected,
            PacingAnalyzer.wpmByAccount(payload),
        )

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            val summary = report.summary
            echo("# pacing (T39) — pacing pre-render")
            echo()
            echo(
                "Scripts: ${summary.scripts} · average score ${summary.averageScore} · " +
                    "high risk: ${summary.highRisk} · medium risk: ${summary.mediumRisk} · " +
                    "FAIL: ${summary.fails} · AVISO: ${summary.warnings}",
            )
            echo()
            for ((_, analysis) in report.analyses.entries.sortedBy { it.value.score }) {
                echo(
                    "- ${analysis.slug} (${analysis.style}): score ${analysis.score} (${analysis.risk}) · " +
                        "hook ${analysis.hookWords} words ≈ ${analysis.hookEstimatedS}s · " +
                        "plan ${analysis.plannedDurationS}s",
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
            if (report.summary.fails > 0) {
                echo()
                echo("GATE pacing: ${report.summary.fails} FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE pacing: OK (${report.summary.warnings} warnings)")
        }
    }
}
