package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.double
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.router.IdeaRouter
import com.rotalex.videostudio.core.engine.router.ScriptDestination
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** `radar` command group (legacy T33 home; T9/T11 metrics land as siblings). */
class RadarCommand : CliktCommand(name = "radar") {
    override fun run() = Unit
}

fun radarCommand(): RadarCommand = RadarCommand().subcommands(RadarRouteCommand())

/**
 * `radar route` (T33) — routes the latest radar snapshot ideas to
 * series episodes, script reinforcements or the brief pool. Proposes
 * only: it never edits series or scripts. `--gate` exits 1 on FAIL
 * findings (missing/broken radar snapshot, broken series files).
 */
class RadarRouteCommand : CliktCommand(name = "route") {
    private val legacy by option("--legacy").path()
    private val epThreshold by option("--ep-threshold").double()
        .default(IdeaRouter.DEFAULT_EP_THRESHOLD)
    private val refThreshold by option("--ref-threshold").double()
        .default(IdeaRouter.DEFAULT_REF_THRESHOLD)
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val guionesDir = payload.resolve("fabrica-guiones").resolve("guiones")
        val scriptDestinations = if (Files.isDirectory(guionesDir)) {
            val reader = LegacyScriptReader()
            val files = Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                    .sorted()
                    .toList()
            }
            files.mapNotNull { file ->
                val script = runCatching { reader.read(file) }.getOrNull()
                    ?: return@mapNotNull null
                val hook = script.beats.firstOrNull()?.voice ?: ""
                ScriptDestination(
                    slug = BibleLintService.slugOf(file.fileName.toString()),
                    account = script.account,
                    topic = script.topic,
                    tokens = SeriesPlanner.contentTokens("${script.topic} $hook").toSet(),
                )
            }
        } else {
            emptyList()
        }

        val report = IdeaRouter().routePayload(
            payloadRoot = payload,
            scriptInputs = scriptDestinations,
            epThreshold = epThreshold,
            refThreshold = refThreshold,
        )
        val fails = report.findings.count { it.severity == "FAIL" }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# router (T33) — idea routing")
            echo()
            echo(
                "Snapshot: ${report.snapshot ?: "(none)"} · ideas: ${report.ideas.size} · " +
                    "EP: ${report.epCount} · reinforcement: ${report.reinforcementCount} · " +
                    "pool: ${report.poolCount}",
            )
            echo()
            echo("**-> EP**")
            for (idea in report.ideas.filter { it.destinationType == "ep" }) {
                echo(
                    "- \"${idea.title}\" -> EP${idea.episodeN} of \"${idea.seriesName}\" " +
                        "(${idea.account}, score ${idea.score})",
                )
                idea.note?.let { note -> echo("  note: $note") }
            }
            echo()
            echo("**-> REINFORCEMENT**")
            for (idea in report.ideas.filter { it.destinationType == "reinforcement" }) {
                echo("- \"${idea.title}\" -> reinforces ${idea.slug} (${idea.account}, score ${idea.score})")
            }
            echo()
            echo("**-> POOL** (${report.poolCount} — pool for new briefs)")
            for (idea in report.ideas.filter { it.destinationType == "pool" }) {
                echo("- \"${idea.title}\" (${idea.host})")
            }
            if (report.findings.isNotEmpty()) {
                echo()
                for (finding in report.findings) {
                    echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                }
            }
        }

        if (gate) {
            if (fails > 0) {
                echo()
                echo("GATE router: $fails FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE router: OK (${report.findings.size} warnings)")
        }
    }
}
