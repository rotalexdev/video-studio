package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.board.BoardBuilder
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

class BoardCommand : CliktCommand(name = "board") {
    override fun help(context: Context): String = "The 9-block matrix board with open-failure findings (T22)."

    private val legacy by option("--legacy").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val report = BoardBuilder().build(payload)

        if (json) {
            echo(
                Json { prettyPrint = true; encodeDefaults = false }
                    .encodeToString(report),
            )
        } else {
            echo("Board")
            val matrix = report.matrix
            echo(
                "Matrix: ${matrix.accounts} accounts · ${matrix.scripts} scripts · " +
                    "${matrix.current.size} with current package",
            )
            if (matrix.withoutPackage.isNotEmpty()) {
                echo("- Without package: ${matrix.withoutPackage.joinToString(", ")}")
            }
            if (report.series.isEmpty()) {
                echo("Series: (none)")
            } else {
                val parts = report.series.joinToString(" · ") { entry ->
                    val episodes = entry.episodes.joinToString(", ").ifEmpty { "empty" }
                    "${entry.account}: \"${entry.name}\" ($episodes)"
                }
                echo("Series: $parts")
            }
            report.data?.let { datos ->
                val summary = datos.entries.sortedBy { it.key }
                    .joinToString(", ") { (state, count) -> "$state: $count" }
                echo("Data: $summary")
            }
            report.vault?.let { vault ->
                echo("Vault: ${vault.pieces} pieces · ${vault.reused} reused")
            }
            report.radar?.let { radar ->
                echo("Radar: latest snapshot ${radar.snapshot} · ${radar.ideas} ideas")
            }
            for ((tool, fails) in report.protection) {
                echo("Protection $tool: ${if (fails == 0) "OK" else "$fails FAIL"}")
            }
            report.brollWithoutCue?.let { pendientes ->
                val count = (pendientes as? JsonArray)?.size ?: 0
                echo("B-roll beats without cue: $count")
            }
            echo("Metrics rows: ${report.metricsRows}")
            for (finding in report.findings) {
                echo("FAIL ${finding.rule} — ${finding.detail}")
            }
            if (report.findings.isEmpty()) {
                echo("No open failures.")
            }
        }

        if (gate && report.findings.isNotEmpty()) {
            throw ProgramResult(1)
        }
    }
}
