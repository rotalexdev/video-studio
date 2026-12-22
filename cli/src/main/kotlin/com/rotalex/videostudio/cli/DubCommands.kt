package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.DubBuildResult
import com.rotalex.videostudio.core.engine.dub.DubBuildException
import com.rotalex.videostudio.core.engine.dub.DubBuilder
import com.rotalex.videostudio.core.engine.dub.DubPlanner
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** `dub` command group (T36 plan; T10 build lands as a sibling). */
class DubCommand : CliktCommand(name = "dub") {
    override fun help(context: Context): String = "Plan and build dubs: plan and build."

    override fun run() = Unit
}

fun dubCommand(): DubCommand = DubCommand().subcommands(DubPlanCommand(), DubBuildCommand())

/**
 * `dub plan` (T36) — decides which slugs deserve a dub and into
 * which languages, from `metricas.csv` performance scores and the
 * already-dubbed set in `guiones-dub/`. Informative gate (always OK).
 */
class DubPlanCommand : CliktCommand(name = "plan") {
    override fun help(context: Context): String = "Dub planner: which slugs to dub into which languages (T36)."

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

/**
 * `dub build <textos.json>` (T10) — assembles the dub script from a
 * reviewed translation JSON and its base script. The output lives
 * in `guiones-dub/` with the `dub:` block (language, base sha256,
 * pending voice); overflow risks print as warnings.
 */
class DubBuildCommand : CliktCommand(name = "build") {
    override fun help(context: Context): String = "Assemble a dub script from a reviewed translation JSON (T10)."

    private val textosFile by argument("textos").path()
    private val legacy by option("--legacy").path()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val fabrica = payload.resolve("fabrica-guiones")
        val textsPath = if (Files.isRegularFile(textosFile)) {
            textosFile
        } else {
            fabrica.resolve(textosFile.toString())
        }
        if (!Files.isRegularFile(textsPath)) {
            echo("[fail] texts file not found: $textsPath")
            throw ProgramResult(5)
        }
        val builder = DubBuilder()
        try {
            val texts = builder.parseTexts(Files.readString(textsPath))
            val basePath = fabrica.resolve("guiones").resolve(texts.baseScript)
            if (!Files.isRegularFile(basePath)) {
                echo("[fail] base script not found: $basePath")
                throw ProgramResult(5)
            }
            val base = LegacyScriptReader().read(basePath)
            val baseSha = ManifestIndex.sha256Hex(basePath)
            val (yaml, warnings) = builder.assemble(base, baseSha, texts)
            val outDir = fabrica.resolve("guiones-dub")
            Files.createDirectories(outDir)
            val outPath = outDir.resolve(builder.outputFileName(texts.baseScript, texts.language))
            Files.writeString(outPath, yaml)

            val result = DubBuildResult(
                outputFile = outPath.fileName.toString(),
                beats = base.beats.size,
                language = texts.language,
                baseSha256 = baseSha,
                warnings = warnings,
            )
            if (json) {
                echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(result))
            } else {
                echo("[ok] $outPath · ${base.beats.size} beats · language ${texts.language} · base sha ${baseSha.take(12)}")
                for (warning in warnings) {
                    echo("  [warning] $warning")
                }
                if (warnings.isEmpty()) {
                    echo("  [ok] no overflow warnings")
                }
                echo("  [pending] verify the target-language voice before exporting")
            }
        } catch (error: DubBuildException) {
            echo("[fail] ${error.message}")
            throw ProgramResult(5)
        } catch (error: IllegalArgumentException) {
            echo("[fail] ${error.message}")
            throw ProgramResult(5)
        }
    }
}
