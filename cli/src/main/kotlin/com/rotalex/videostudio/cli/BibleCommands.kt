package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.BibleLintReport
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class BibleCommand : CliktCommand(name = "bible") {
    override fun help(context: Context): String = "Lint scripts against account bibles."

    override fun run() = Unit
}

class BibleLintCommand : CliktCommand(name = "lint") {
    override fun help(context: Context): String = "Lint scripts against their account bibles (T14)."

    private val path by argument("path").path()
    private val account by option("--account")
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

        val reader = LegacyScriptReader()
        val scripts = try {
            files.map { file -> BibleLintService.slugOf(file.fileName.toString()) to reader.read(file) }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val store = FileAccountStore(Workspace.detect().root)
        val reports = BibleLintService(store).lint(scripts, accountId = account)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(BibleLintReport(reports)))
        } else {
            for (report in reports) {
                echo("## ${report.slug} (account: ${report.account})")
                for (check in report.checks) {
                    val mark = if (check.ok) "PASS" else "FAIL"
                    if (check.detail.isEmpty()) {
                        echo("- $mark ${check.check}")
                    } else {
                        echo("- $mark ${check.check} — ${check.detail}")
                    }
                }
                echo()
            }
            val total = reports.sumOf { it.checks.size }
            val failures = reports.sumOf { it.failures.size }
            echo("Result: ${total - failures}/$total checks passed (${reports.size} scripts, $failures failures)")
        }

        if (gate && reports.any { it.failures.isNotEmpty() }) {
            throw ProgramResult(1)
        }
    }
}
