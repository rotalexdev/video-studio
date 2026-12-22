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
import com.rotalex.videostudio.core.domain.PlaybookReport
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import com.rotalex.videostudio.core.engine.playbook.PlaybookAccountInput
import com.rotalex.videostudio.core.engine.playbook.PlaybookGenerator
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `playbook` (T24) — per-account comment playbooks. Default prints
 * the first account playbook plus the summary (legacy dry-run);
 * `--escribir` writes `fabrica-guiones/playbooks/<cuenta>.md`.
 * `--gate` exits 1 on P1/P2 failures over the written sheets.
 */
class PlaybookCommand : CliktCommand(name = "playbook") {
    override fun help(context: Context): String = "Per-account comment playbooks with templates and golden rules (T24)."

    private val legacy by option("--legacy").path()
    private val escribir by option("--escribir").flag().help("Write the playbook file(s) to disk.")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val generator = PlaybookGenerator()
        val identity = IdentityChecker()

        val accounts = try {
            identity.readLegacyAccounts(payload)?.map { account ->
                PlaybookAccountInput(id = account.id, personality = account.personality)
            }
        } catch (error: Exception) {
            echo("Could not read legacy cuentas.yml: ${error.message}")
            throw ProgramResult(5)
        } ?: FileAccountStore(Workspace.detect().root).list().map { account ->
            PlaybookAccountInput(id = account.id, personality = account.personality ?: "")
        }

        val templates = try {
            generator.loadTemplates(payload)
        } catch (error: Exception) {
            echo("Could not load playbook templates: ${error.message}")
            throw ProgramResult(5)
        }
        val series = SeriesPlanner().readSeries(payload)

        val sheets = accounts.map { account ->
            val (tone, treatment) = generator.toneOf(payload, account)
            val (seriesName, nextEpisode) = generator.nextEpisode(series, account.id)
            account.id to generator.generate(
                account = account,
                tone = tone,
                treatment = treatment,
                seriesName = seriesName,
                nextEpisodeText = nextEpisode,
                templatesText = templates[account.id],
            )
        }

        val playbooksDir = generator.playbooksDir(payload)
        if (escribir) {
            Files.createDirectories(playbooksDir)
            for ((accountId, sheet) in sheets) {
                Files.writeString(playbooksDir.resolve("$accountId.md"), sheet)
            }
        }

        val findings = if (gate) generator.gate(accounts, playbooksDir) else emptyList()
        val report = PlaybookReport(
            accounts = accounts.map { it.id },
            types = PlaybookGenerator.TYPES,
            written = escribir,
            findings = findings,
        )

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# Comment playbooks per account (T24)")
            echo()
            if (escribir) {
                echo("Written: " + sheets.joinToString(", ") { "playbooks/${it.first}.md" })
                echo()
            }
            if (!escribir && sheets.isNotEmpty()) {
                echo(sheets.first().second)
                echo()
                echo("(other accounts: run with --escribir to write them all under playbooks/)")
            }
            for ((accountId, sheet) in sheets) {
                val templateCount = PlaybookGenerator.TYPES.count { type -> "**$type**" in sheet }
                echo("## $accountId")
                echo()
                echo("$templateCount templates · ${PlaybookGenerator.GOLDEN_RULES.size} rules · playbook ready to use")
                echo()
            }
            if (sheets.isEmpty()) {
                echo("No accounts configured. Use `account add <id>` or `account import <file.zip>`.")
            }
        }

        if (gate && findings.isNotEmpty()) {
            val first = findings.first()
            echo()
            echo("GATE playbook: ${first.rule} ${first.detail}")
            throw ProgramResult(1)
        }
        if (gate) {
            echo()
            echo("GATE playbook: OK (${accounts.size} playbooks, ${PlaybookGenerator.TYPES.size} templates each)")
        }
    }
}
