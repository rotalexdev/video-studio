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
import com.rotalex.videostudio.core.domain.CalendarAccountInput
import com.rotalex.videostudio.core.domain.CampaignFinding
import com.rotalex.videostudio.core.engine.calendar.CalendarPlanner
import com.rotalex.videostudio.core.engine.calendar.CalendarScriptInput
import com.rotalex.videostudio.core.engine.campaign.CampaignPlanner
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import java.nio.file.Files
import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `campaign` (T42) — weekly campaigns over the calendar plan built
 * in-process for the anchored week (all published included, like the
 * legacy `--todos` run). Always writes the week file
 * `fabrica-guiones/campanas/<monday>.md`. `--gate` exits 1 on FAIL
 * findings.
 */
class CampaignCommand : CliktCommand(name = "campaign") {
    override fun help(context: Context): String = "Weekly campaigns over the calendar plan with bio CTA (T42)."

    private val legacy by option("--legacy").path()
    private val desde by option("--desde")
        .help("Monday of the campaign week (YYYY-MM-DD); other weekdays re-anchor with a C2 aviso")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val planner = CampaignPlanner()

        val seedFindings = mutableListOf<CampaignFinding>()
        val requested = desde?.let { raw ->
            runCatching { LocalDate.parse(raw) }.getOrNull() ?: run {
                seedFindings += CampaignFinding(
                    severity = "FAIL",
                    rule = "C1-fecha",
                    detail = "--desde '$raw' is not YYYY-MM-DD",
                )
                null
            }
        }
        val (week, anchorFindings) = planner.anchorWeek(requested)
        seedFindings += anchorFindings

        val accounts = try {
            CalendarPlanner.legacyAccounts(payload)
        } catch (error: Exception) {
            echo("Could not read legacy cuentas.yml: ${error.message}")
            throw ProgramResult(5)
        } ?: FileAccountStore(Workspace.detect().root).list().map { account ->
            CalendarAccountInput(
                account = account.id,
                schedule = account.publication?.schedule ?: "",
            )
        }

        val guionesDir = payload.resolve("fabrica-guiones").resolve("guiones")
        val scriptFiles = if (Files.isDirectory(guionesDir)) {
            Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                    .sorted()
                    .toList()
            }
        } else {
            emptyList()
        }
        val reader = LegacyScriptReader()
        val scripts = mutableListOf<CalendarScriptInput>()
        val scriptSlugs = mutableSetOf<String>()
        try {
            for (file in scriptFiles) {
                val script = reader.read(file)
                val slug = BibleLintService.slugOf(file.fileName.toString())
                scriptSlugs += slug
                scripts += CalendarScriptInput(
                    slug = slug,
                    account = script.account,
                    topic = script.topic,
                    sha256 = ManifestIndex.sha256Hex(file),
                )
            }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        val plan = CalendarPlanner().build(
            payloadRoot = payload,
            from = week,
            accounts = accounts,
            scripts = scripts,
            includePublished = true,
        )
        val bios = try {
            planner.readLegacyBios(payload)
        } catch (error: Exception) {
            echo("Could not read legacy cuentas.yml bios: ${error.message}")
            throw ProgramResult(5)
        } ?: accounts.associate { it.account to "" }

        val base = planner.build(
            week = week,
            planEntries = plan.entries,
            bios = bios,
            series = SeriesPlanner().readSeries(payload),
            scriptSlugs = scriptSlugs,
        )
        val report = base.copy(findings = seedFindings + base.findings)

        val campaignsDir = planner.campaignsDir(payload)
        Files.createDirectories(campaignsDir)
        val weekFile = campaignsDir.resolve("$week.md")
        Files.writeString(weekFile, planner.renderWeek(report))

        val fails = report.findings.count { it.severity == "FAIL" }
        val slots = report.campaigns.sumOf { it.slots }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# campaign (T42) — weekly campaigns")
            echo()
            echo(
                "Week: $week · campaigns: ${report.campaigns.size} · slots: $slots · " +
                    "plan: campanas/$week.md · FAIL: $fails · AVISO: ${report.findings.size - fails}",
            )
            echo()
            for (finding in report.findings) {
                echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
            }
        }

        if (gate) {
            if (fails > 0) {
                echo()
                echo("GATE campaign: $fails FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE campaign: OK (${report.findings.size} warnings)")
        }
    }
}
