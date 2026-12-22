package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.audio.AudioQaAnalyzer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class QaCommand : CliktCommand(name = "qa") {
    override fun help(context: Context): String = "Quality checks: audio QA."

    override fun run() = Unit
}

class QaAudioCommand : CliktCommand(name = "audio") {
    override fun help(context: Context): String = "Audio QA: silence, clipping, levels (T28)."

    private val legacy by option("--legacy").path()
    private val all by option("--all").flag()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val report = AudioQaAnalyzer().analyze(payload, includeStale = all)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo(
                "Audio QA: ${report.packageCount} packages · ${report.beatCount} beats analyzed · " +
                    "FAIL: ${report.fails} · ACCEPTED: ${report.accepted} · WARN: ${report.warnings}",
            )
            for (pkg in report.packages) {
                echo("- ${pkg.pkg} (${pkg.state}): ${pkg.beats.size} beats")
                for (beat in pkg.beats) {
                    echo(
                        "  - ${beat.id}: ${beat.durationS}s · peak ${beat.peakDbfs} dBFS · " +
                            "RMS ${beat.rmsDbfs} dBFS · tail ${beat.tailSilencePct}% silence",
                    )
                }
            }
            for (finding in report.findings) {
                echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                val note = finding.note
                if (finding.severity == "ACCEPTED" && !note.isNullOrEmpty()) {
                    echo("  - operator note: ${note.take(200)}")
                }
            }
            if (gate) {
                if (report.fails > 0) {
                    echo("GATE qa_audio: ${report.fails} FAIL")
                } else {
                    echo("GATE qa_audio: OK (${report.warnings} warnings)")
                }
            }
        }

        if (gate && report.fails > 0) {
            throw ProgramResult(1)
        }
    }
}
