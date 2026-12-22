package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.retention.RetentionAnalyzer
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `retention` (T27) — per-beat retention drop analysis over the
 * platform curves at `<payload>/fabrica-guiones/metricas/retencion/`.
 * With no CSVs it reports the `R0-sin-datos` aviso and passes the
 * gate. `--gate` exits 1 on any FAIL finding.
 */
class RetentionCommand : CliktCommand(name = "retention") {
    override fun help(context: Context): String = "Per-beat retention drop analysis from platform curves (T27)."

    private val legacy by option("--legacy").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val fabrica = payload.resolve("fabrica-guiones")

        val guionesDir = fabrica.resolve("guiones")
        val beatsBySlug = if (Files.isDirectory(guionesDir)) {
            val reader = LegacyScriptReader()
            val files = Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                    .sorted()
                    .toList()
            }
            try {
                files.associate { file ->
                    BibleLintService.slugOf(file.fileName.toString()) to reader.read(file).beats
                }
            } catch (error: IllegalArgumentException) {
                echo(error.message)
                throw ProgramResult(5)
            }
        } else {
            emptyMap()
        }

        val retentionDir = fabrica.resolve("metricas").resolve("retencion")
        val curves = if (Files.isDirectory(retentionDir)) {
            Files.list(retentionDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".csv") }
                    .sorted()
                    .toList()
                    .map { file ->
                        file.fileName.toString().removeSuffix(".csv") to Files.readString(file)
                    }
            }
        } else {
            emptyList()
        }

        val report = RetentionAnalyzer().analyzeAll(curves, beatsBySlug)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            val summary = report.summary
            echo("# retention (T27) — retention by beat")
            echo()
            echo(
                "CSVs: ${summary.csvs} · analyzed: ${summary.analyzed} · " +
                    "FAIL: ${summary.fails} · AVISO: ${summary.warnings}",
            )
            echo()
            if (curves.isEmpty()) {
                echo("(no data yet — the expected schema is in the findings R0)")
                echo()
            }
            for ((slug, analysis) in report.analyses) {
                echo("**$slug**: final retention ${analysis.finalRetentionPct}% · worst beat: ${analysis.worstBeatId}")
                for (beat in analysis.beats) {
                    if (beat.dropPoints == null) {
                        echo("- ${beat.id} (${beat.role}): no seconds with data")
                    } else {
                        echo(
                            "- ${beat.id} (${beat.role}): ${beat.pctStart}% -> ${beat.pctEnd}% " +
                                "(drop ${beat.dropPoints} pts)",
                        )
                    }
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
            val fails = report.summary.fails
            if (fails > 0) {
                echo()
                echo("GATE retention: $fails FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE retention: OK (${report.summary.warnings} warnings)")
        }
    }
}
