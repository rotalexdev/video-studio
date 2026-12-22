package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.VaultFinding
import com.rotalex.videostudio.core.domain.VaultReport
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.vault.VaultBuilder
import com.rotalex.videostudio.core.engine.vault.VaultScriptInput
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `vault` (T21) — validated-material vault over the official
 * scripts plus the manual catalogue. Default prints the plan;
 * `--nuevo <script>` checks a new script's pieces against the
 * vault. `--gate` exits 1 on FAIL findings (B1/B2/B3/B5).
 */
class VaultCommand : CliktCommand(name = "vault") {
    override fun help(context: Context): String = "Vault: reuse check for hooks, CTAs and claims (T21)."

    private val legacy by option("--legacy").path()
    private val planFlag by option("--plan").flag()
    private val nuevo by option("--nuevo").path()
        .help("New script file to check against the vault")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val fabrica = payload.resolve("fabrica-guiones")
        val builder = VaultBuilder()

        val guionesDir = fabrica.resolve("guiones")
        val inputs = if (Files.isDirectory(guionesDir)) {
            val reader = LegacyScriptReader()
            val files = Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                    .sorted()
                    .toList()
            }
            files.mapNotNull { file ->
                val script = runCatching { reader.read(file) }.getOrNull() ?: return@mapNotNull null
                VaultScriptInput(
                    slug = BibleLintService.slugOf(file.fileName.toString()),
                    account = script.account,
                    script = script,
                )
            }
        } else {
            emptyList()
        }

        val manualFile = fabrica.resolve("boveda").resolve("manual.yml")
        val manualText = if (Files.isRegularFile(manualFile)) {
            Files.readString(manualFile)
        } else {
            null
        }
        val (items, manualFindings) = builder.build(inputs, manualText)

        val accounts = try {
            IdentityChecker().readLegacyAccounts(payload)?.map { it.id }
        } catch (error: Exception) {
            echo("Could not read legacy cuentas.yml: ${error.message}")
            throw ProgramResult(5)
        } ?: FileAccountStore(Workspace.detect().root).list().map { it.id }

        val (planLines, planFindings) = builder.plan(accounts, items, manualFindings, inputs.size)
        val findings = planFindings.toMutableList()

        val nuevoFile = nuevo
        val nuevoLines = if (nuevoFile != null) {
            val header = listOf("", "## New script: ${nuevoFile.fileName}", "")
            try {
                val script = LegacyScriptReader().read(nuevoFile)
                val (lines, newFindings) = builder.checkNew(items, script)
                findings += newFindings
                header + lines
            } catch (error: Exception) {
                findings += VaultFinding(
                    "FAIL",
                    "B5-lectura",
                    "${nuevoFile.fileName}: ${error.message}",
                )
                header + listOf("(could not read: ${error.message})")
            }
        } else {
            emptyList()
        }

        val reused = items.count { builder.usageState(it).first == "REUSED" }
        val fails = findings.count { it.severity == "FAIL" }

        if (json) {
            echo(
                Json { prettyPrint = true; encodeDefaults = true }
                    .encodeToString(
                        VaultReport(
                            pieces = items.size,
                            reused = reused,
                            findings = findings,
                        ),
                    ),
            )
        } else {
            echo(planLines.joinToString("\n"))
            if (nuevoLines.isNotEmpty()) {
                echo(nuevoLines.joinToString("\n"))
            }
            echo()
            echo("VAULT: $fails FAIL · ${findings.size - fails} warnings")
        }

        if (gate) {
            if (fails > 0) {
                echo()
                echo("GATE vault: $fails FAIL")
                for (finding in findings.filter { it.severity == "FAIL" }) {
                    echo("  ${finding.rule}: ${finding.detail}")
                }
                throw ProgramResult(1)
            }
            echo()
            echo("GATE vault: OK")
        }
    }
}
