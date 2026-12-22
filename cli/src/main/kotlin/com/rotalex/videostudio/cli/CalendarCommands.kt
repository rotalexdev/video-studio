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
import com.rotalex.videostudio.core.engine.calendar.CalendarPlanner
import com.rotalex.videostudio.core.engine.calendar.CalendarScriptInput
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `calendar` (T23) — publication calendar over the ready packages.
 * Accounts and base times come from the legacy `cuentas.yml` when the
 * payload provides it, otherwise from the canonical account store
 * (`publication.schedule`). `--desde` defaults to the next Monday in
 * America/Argentina/Buenos_Aires (UTC-3); an invalid date fails the
 * gate immediately, like the legacy tool.
 */
class CalendarCommand : CliktCommand(name = "calendar") {
    override fun help(context: Context): String = "Publication calendar over sha-ready packages (T23)."

    private val legacy by option("--legacy").path()
    private val desde by option("--desde").help("Start date (YYYY-MM-DD).")
    private val todos by option("--todos").flag().help("Include already published entries.")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val from = if (desde != null) {
            runCatching { LocalDate.parse(desde) }.getOrNull() ?: run {
                echo("GATE calendar: invalid date '$desde' (expected YYYY-MM-DD)")
                throw ProgramResult(1)
            }
        } else {
            CalendarPlanner.nextMonday(LocalDate.now(ZoneOffset.ofHours(-3)))
        }

        val payload = legacy ?: Workspace.detect().root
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
        val files = if (Files.isDirectory(guionesDir)) {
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
        val scripts = try {
            files.map { file ->
                val script = reader.read(file)
                CalendarScriptInput(
                    slug = BibleLintService.slugOf(file.fileName.toString()),
                    account = script.account,
                    topic = script.topic,
                    sha256 = ManifestIndex.sha256Hex(file),
                )
            }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        val report = CalendarPlanner().build(
            payloadRoot = payload,
            from = from,
            accounts = accounts,
            scripts = scripts,
            includePublished = todos,
        )

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# Publication calendar (from ${report.from})")
            echo()
            if (report.entries.isEmpty()) {
                echo("(no ready packages to schedule: everything published or no current package)")
                echo()
            } else {
                echo("| date | time (TT / IG / YT) | account | slug | dur | series | kit |")
                echo("|---|---|---|---|---|---|---|")
                for (entry in report.entries) {
                    val schedules = entry.schedules
                    val duration = entry.durationS?.let { "${it.toInt()}s" } ?: "-"
                    val kit = if (entry.kitReady) "ready" else "generate"
                    echo(
                        "| ${entry.date} | ${schedules["tiktok"]} / ${schedules["reels"]} / ${schedules["shorts"]} " +
                            "| ${entry.account} | ${entry.slug} | $duration " +
                            "| ${entry.series ?: "-"} | $kit |",
                    )
                }
                echo()
                echo(
                    "Publishing: TikTok first, +30 min Instagram Reels, +60 min YouTube Shorts " +
                        "(same stagger as publish kit).",
                )
                echo()
            }
            for (finding in report.findings) {
                echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
            }
            if (report.findings.isNotEmpty()) echo()
        }

        if (gate) {
            val fails = report.findings.count { it.severity == "FAIL" }
            if (fails > 0) {
                echo()
                echo("GATE calendar: $fails FAIL")
                for (finding in report.findings.filter { it.severity == "FAIL" }) {
                    echo("  ${finding.rule}: ${finding.detail}")
                }
                throw ProgramResult(1)
            }
            echo()
            echo("GATE calendar: OK (${report.entries.size} entries from ${report.from})")
        }
    }
}
