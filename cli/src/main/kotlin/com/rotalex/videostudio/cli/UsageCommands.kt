package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.usage.UsageTracker
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `usage` (T45) — platform usage stock measured from disk artifacts.
 * Informative by definition: the gate always passes.
 */
class UsageCommand : CliktCommand(name = "usage") {
    override fun help(context: Context): String = "Platform usage stock tracker measured from disk (T45)."

    private val legacy by option("--legacy").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val report = UsageTracker().build(payload)
        val summary = report.summary

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# usage (T45) — platform usage")
            echo()
            echo("Packages: ${summary.packages} · total usage ≈ ${summary.platformMb} MB")
            echo()
            echo(
                "**TTS**: ${summary.ttsUniqueSyntheses} unique syntheses · " +
                    "${summary.ttsSeconds}s of voice · ${summary.ttsAudioMb} MB in wavs",
            )
            echo(
                "**Web**: ${summary.webQueriesPerRadar} queries × ${summary.webSnapshots} snapshots ≈ " +
                    "${summary.webRadarSearchesEstimated} radar searches · " +
                    "${summary.webVerifierRuns} verifier runs",
            )
            echo(
                "**Render**: ${summary.renderMp4s} mp4 · ${summary.renderFrames} frames · " +
                    "${summary.renderMb} MB",
            )
            echo("**Derivatives**: ${summary.derivativesMb} MB (covers + posters + kits)")
            echo()
            echo("| slug | beats | syntheses | audio s | frames | render MB | covers |")
            echo("|---|---|---|---|---|---|---|")
            for (pkg in report.packages) {
                echo(
                    "| ${pkg.slug} | ${pkg.beats} | ${pkg.uniqueSyntheses} | ${pkg.audioSeconds} | " +
                        "${pkg.renderFrames} | ${UsageTracker.mb(pkg.renderBytes)} | ${pkg.covers} |",
                )
            }
        }

        if (gate) {
            echo()
            echo("GATE usage: OK (informative — usage is not breakage)")
        }
    }
}
