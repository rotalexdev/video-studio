package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.double
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.broll.BrollAdvisor
import com.rotalex.videostudio.core.engine.broll.BrollScriptInput
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `broll` (T19) — deterministic b-roll coverage and search-term
 * suggestions from `broll/banco.yml`. Never writes scripts.
 * `--gate` exits 1 when coverage falls below `--cobertura-min`
 * (default 60%).
 */
class BrollCommand : CliktCommand(name = "broll") {
    override fun help(context: Context): String = "Deterministic b-roll bank suggestions and coverage (T19)."

    private val legacy by option("--legacy").path()
    private val guion by option("--guion").path()
    private val gate by option("--gate").flag()
    private val coberturaMin by option("--cobertura-min").double().default(60.0)
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val advisor = BrollAdvisor()
        val bank = try {
            advisor.readBank(payload)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        val reader = LegacyScriptReader()
        val inputs: List<BrollScriptInput> = if (guion != null) {
            val file = guion!!
            if (!Files.isRegularFile(file)) {
                echo("Script not found: $file")
                throw ProgramResult(5)
            }
            val script = try {
                reader.read(file)
            } catch (error: IllegalArgumentException) {
                echo(error.message)
                throw ProgramResult(5)
            }
            listOf(
                BrollScriptInput(
                    slug = file.fileName.toString()
                        .removeSuffix(".yaml").removeSuffix(".yml"),
                    fileName = file.fileName.toString(),
                    script = script,
                ),
            )
        } else {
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
            files.mapNotNull { file ->
                val script = runCatching { reader.read(file) }.getOrNull() ?: return@mapNotNull null
                BrollScriptInput(
                    slug = BibleLintService.slugOf(file.fileName.toString()),
                    fileName = file.fileName.toString(),
                    script = script,
                )
            }
        }

        val report = advisor.analyze(inputs, bank, advisor.manifestDurations(payload))

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo(
                "B-ROLL: coverage ${report.coveragePct}% " +
                    "(${report.defined}/${report.totalBeats} beats, ${report.pending.size} to define)",
            )
            for (row in report.pending) {
                val suggestion = row.suggestion
                val duration = row.durationS?.toString() ?: "?"
                val terms = suggestion?.searchTerms?.joinToString("; ") ?: ""
                echo("  ${row.script} · ${row.beat.padEnd(14)} ${duration.padStart(5)}s -> $terms")
            }
            if (report.shoppingList.isNotEmpty()) {
                echo()
                echo("Shopping list (grouped by search):")
                for (group in report.shoppingList) {
                    echo(
                        "- ${group.searchTerms} — ${group.totalSeconds}s in " +
                            "${group.beats.size} beat(s): ${group.beats.joinToString(", ")}",
                    )
                }
            }
            if (report.pending.isEmpty()) {
                echo("Matrix complete: every beat has b-roll defined.")
            }
        }

        if (gate && report.coveragePct < coberturaMin) {
            echo()
            echo("GATE b-roll: coverage ${report.coveragePct}% < $coberturaMin%")
            throw ProgramResult(1)
        }
        if (gate) {
            echo()
            echo("GATE b-roll: OK (coverage ${report.coveragePct}%)")
        }
    }
}
