package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.status.TandaStatusChecker
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class StatusCommand : CliktCommand(name = "status") {
    override fun help(context: Context): String = "Tanda status: up-to-date vs pending scripts by sha."

    private val legacy by option("--legacy").path()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val report = TandaStatusChecker().check(payload)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("== UP TO DATE ==")
            for (entry in report.upToDate) {
                echo("  ${entry.file}  ->  salidas/${entry.slug}/  [${entry.detail}]")
            }
            echo("== PENDING ==")
            if (report.pending.isEmpty()) {
                echo("  (none)")
            } else {
                for (entry in report.pending) {
                    echo("  ${entry.file}  ->  slug ${entry.slug}  [${entry.detail}]")
                }
            }
            for (warning in report.warnings) {
                echo("WARNING: $warning")
            }
        }

        if (report.pending.isNotEmpty()) {
            throw ProgramResult(1)
        }
    }
}
