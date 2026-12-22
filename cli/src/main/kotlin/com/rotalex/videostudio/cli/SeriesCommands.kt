package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import com.rotalex.videostudio.core.engine.series.SeriesScriptInput
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `series` (T16) — series plan per account with episode states derived
 * from disk. `--nuevo <script>` reports which series episodes the new
 * script topic matches (overlap ≥ 0.55) without writing anything.
 * `--gate` exits 1 on any FAIL finding.
 */
class SeriesCommand : CliktCommand(name = "series") {
    override fun help(context: Context): String = "Series plan with disk-derived episode states and G1-G5 gates (T16)."

    private val legacy by option("--legacy").path()
    private val nuevo by option("--nuevo").path()
        .help("New script file to match against the series episodes")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val planner = SeriesPlanner()
        val series = planner.readSeries(payload)

        val guionesDir = payload.resolve("fabrica-guiones").resolve("guiones")
        val scriptFiles = if (Files.isDirectory(guionesDir)) {
            Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                    .sorted()
                    .toList()
            }
        } else {
            emptyList()
        }
        val reader = LegacyScriptReader()
        val scripts = try {
            scriptFiles.map { file ->
                val script = reader.read(file)
                SeriesScriptInput(
                    slug = BibleLintService.slugOf(file.fileName.toString()),
                    topic = script.topic,
                    sha256 = ManifestIndex.sha256Hex(file),
                )
            }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        val report = planner.build(payload, series, scripts)
        val fails = report.findings.count { it.severity == "FAIL" }
        val warnings = report.findings.size - fails

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            for (entry in report.series) {
                echo("== ${entry.account} · \"${entry.name}\" (series/${entry.file})")
                echo("   premise: ${entry.premise.trim().take(110)}...")
                for (episode in entry.episodes) {
                    val state = episode.state.padEnd(20)
                    echo("   EP${episode.n} [$state] ${episode.topic}  (${episode.slug ?: "-"})")
                }
                entry.nextEpisode?.let { next ->
                    val topic = entry.episodes.firstOrNull { it.n == next }?.topic.orEmpty()
                    echo("   -> next to produce: EP$next \"$topic\"")
                }
                echo()
            }
            for (finding in report.findings) {
                echo("  [${finding.severity}] ${finding.rule}: ${finding.detail}")
            }
            echo("SERIES: $fails FAIL · $warnings warnings")
        }

        val nuevoFile = nuevo
        if (nuevoFile != null) {
            if (!Files.isRegularFile(nuevoFile)) {
                echo("Script not found: $nuevoFile")
                throw ProgramResult(5)
            }
            val newScript = try {
                reader.read(nuevoFile)
            } catch (error: IllegalArgumentException) {
                echo(error.message)
                throw ProgramResult(5)
            }
            val matches = planner.matchNewTopic(newScript.topic, series)
            echo("new script: ${nuevoFile.fileName} · topic \"${newScript.topic}\"")
            if (matches.isEmpty()) {
                echo("  matches no series episode (out of arc or new series)")
            } else {
                for (match in matches) {
                    echo(
                        "  matches EP${match.episodeN} of \"${match.seriesName}\" (${match.account}) " +
                            "— overlap ${match.overlap}. If it is that EP, set its guion_slug.",
                    )
                }
            }
        }

        if (gate && fails > 0) {
            throw ProgramResult(1)
        }
    }
}
