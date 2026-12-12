package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.WordLintReport
import com.rotalex.videostudio.core.engine.ab.AbHookPlanner
import com.rotalex.videostudio.core.engine.ab.HookBibleInput
import com.rotalex.videostudio.core.engine.ab.HookScriptInput
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.script.ScriptValidator
import com.rotalex.videostudio.core.engine.script.WordFilter
import com.rotalex.videostudio.core.engine.script.WordListLoader
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ScriptCommand : CliktCommand(name = "script") {
    override fun run() = Unit
}

class ScriptValidateCommand : CliktCommand(name = "validate") {
    private val file by argument("file").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val script = try {
            LegacyScriptReader().read(file)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val validation = ScriptValidator().validate(script)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(validation))
        } else {
            echo("script: $file")
            validation.checks.forEach { check ->
                echo("${if (check.ok) "PASS" else "FAIL"} ${check.id} — ${check.detail}")
            }
            val passed = validation.checks.count { it.ok }
            echo("${if (validation.ok) "valid" else "invalid"}: $passed/${validation.checks.size} checks passed")
        }

        if (gate && !validation.ok) {
            throw ProgramResult(1)
        }
    }
}

class ScriptLintCommand : CliktCommand(name = "lint") {
    private val path by argument("path").path()
    private val words by option("--words").path()
    private val captionsDir by option("--captions").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        if (!Files.exists(path)) {
            echo("Path not found: $path")
            throw ProgramResult(5)
        }
        val files = if (Files.isDirectory(path)) {
            Files.list(path).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter {
                        val name = it.fileName.toString()
                        name.endsWith(".yaml") || name.endsWith(".yml")
                    }
                    .sorted()
                    .toList()
            }
        } else {
            listOf(path)
        }
        if (files.isEmpty()) {
            echo("No scripts found in $path")
            throw ProgramResult(5)
        }

        val loader = WordListLoader()
        val wordList = try {
            if (words != null) loader.load(words!!) else loader.loadBundled()
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val reader = LegacyScriptReader()
        val scripts = try {
            files.map { file -> BibleLintService.slugOf(file.fileName.toString()) to reader.read(file) }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        val filter = WordFilter(wordList)
        val findings = scripts.flatMap { (slug, script) ->
            val fromScript = filter.scanScript(slug, script)
            val fromCaptions = captionsDir?.let { filter.scanCaptions(slug, script.account, it) }
                ?: emptyList()
            fromScript + fromCaptions
        }
        val blocking = findings.count { it.severity == "blocking" }
        val soft = findings.size - blocking

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(WordLintReport(findings, wordList.entries.size)))
        } else if (findings.isEmpty()) {
            echo("Clean: no risky terms found (${wordList.entries.size} terms).")
        } else {
            val sorted = findings.sortedWith(compareBy({ it.severity != "blocking" }, { it.slug }))
            for (finding in sorted) {
                echo(
                    "${finding.severity.uppercase()} ${finding.slug} ${finding.beat}/${finding.field} " +
                        "${finding.category} ${finding.term} -> ${finding.replacement}",
                )
            }
            echo("Result: $blocking blocking, $soft soft findings (${wordList.entries.size} terms)")
        }

        if (gate && blocking > 0) {
            throw ProgramResult(1)
        }
    }
}

/**
 * `script ab` (T26) — A/B hook experiments: validated variant hooks
 * from other scripts of the matrix. `--escribir <slug>:<n>` writes
 * the variant script under `ab/` (never in `guiones/`). The gate
 * always passes: blocked candidates are never proposed.
 */
class ScriptAbCommand : CliktCommand(name = "ab") {
    private val legacy by option("--legacy").path()
    private val escribir by option("--escribir")
        .help("Write variant N of a slug (SLUG:N) under the destination dir")
    private val destino by option("--destino").path()
    private val words by option("--words").path()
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
        val inputs = try {
            files.map { file ->
                val script = reader.read(file)
                HookScriptInput(
                    slug = BibleLintService.slugOf(file.fileName.toString()),
                    account = script.account,
                    fileName = file.fileName.toString(),
                    script = script,
                )
            }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        val wordList = words?.let { WordListLoader().load(it) } ?: WordListLoader().loadBundled()
        val planner = AbHookPlanner(wordList)
        val store = FileAccountStore(Workspace.detect().root)
        fun bibleOf(account: String): HookBibleInput =
            planner.readLegacyBible(payload, account)
                ?: store.get(account)?.bible?.let { bible ->
                    HookBibleInput(
                        forbiddenPhrases = bible.forbiddenPhrases,
                        avoidedVocab = bible.avoidedVocab,
                        maxWords = bible.maxWords,
                    )
                }
                ?: HookBibleInput()

        val report = planner.report(inputs, ::bibleOf)

        val escribirSpec = escribir
        if (escribirSpec != null) {
            val parts = escribirSpec.split(":")
            val variantNumber = parts.getOrNull(1)?.toIntOrNull()
            if (parts.size != 2 || variantNumber == null) {
                echo("[error] --escribir expects SLUG:N, got $escribirSpec")
                throw ProgramResult(5)
            }
            val slug = parts[0]
            val experiment = report.experiments.firstOrNull { it.slug == slug }
            if (experiment == null || variantNumber !in 1..experiment.variants.size) {
                echo("[error] $slug has no variant $variantNumber")
                throw ProgramResult(5)
            }
            val source = inputs.first { it.slug == slug }
            val variant = experiment.variants[variantNumber - 1]
            val destinationDir = destino ?: payload.resolve("fabrica-guiones").resolve("ab")
            val targetDir = destinationDir.resolve(slug)
            Files.createDirectories(targetDir)
            val target = targetDir.resolve(planner.variantFileName(source.fileName, variantNumber))
            Files.writeString(
                target,
                planner.variantScriptYaml(source.script, slug, variantNumber, variant),
            )
            echo("[ok] variant written: $target")
        }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            val summary = report.summary
            echo("# ab_hooks (T26) — A/B hooks")
            echo()
            echo(
                "${summary.withVariants}/${summary.scripts} scripts with proposed variants · " +
                    "${summary.totalVariants} variants · publish the pair, measure (T9), bake the winner",
            )
            echo()
            for (experiment in report.experiments) {
                echo("**${experiment.slug}** (${experiment.account})")
                echo("- original: \"${experiment.original}\"")
                experiment.variants.forEachIndexed { index, variant ->
                    val marker = if (variant.crossVoice) " (cross-voice)" else ""
                    echo(
                        "- variant ${index + 1}$marker <- ${variant.origin}: \"${variant.text}\" " +
                            "(${variant.checks.words} words, checks OK)",
                    )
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
            echo()
            echo("GATE ab_hooks: OK (${report.findings.size} warnings, 0 fails)")
        }
    }
}
