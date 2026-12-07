package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.domain.WordLintReport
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
