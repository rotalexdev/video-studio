package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.fatigue.CalendarRead
import com.rotalex.videostudio.core.engine.fatigue.FormatFatigueAnalyzer
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** `format` command group (legacy T43 home). */
class FormatCommand : CliktCommand(name = "format") {
    override fun help(context: Context): String = "Format checks over the visible plan (fatigue)."

    override fun run() = Unit
}

/**
 * `format fatigue` (T43) — detects format repetition over the visible
 * calendar plan (`reportes/calendario.json`, legacy or Kotlin shape).
 * Only a missing/broken calendar fails; fatigue itself is editorial
 * advice. `--gate` exits 1 on FAIL findings.
 */
class FatigueCommand : CliktCommand(name = "fatigue") {
    override fun help(context: Context): String = "Format repetition detector over the visible plan (T43)."

    private val legacy by option("--legacy").path()
    private val racha by option("--racha").int()
        .help("Consecutive same-style slots that count as a long streak (default 3)")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val analyzer = FormatFatigueAnalyzer()

        val report = when (val read = FormatFatigueAnalyzer.readCalendar(
            FormatFatigueAnalyzer.calendarFile(payload),
        )) {
            CalendarRead.Missing -> analyzer.missingCalendarReport()
            CalendarRead.Broken -> analyzer.brokenCalendarReport()
            is CalendarRead.Found -> analyzer.analyze(
                slots = read.slots,
                styleBySlug = styleBySlug(payload),
                streak = racha ?: FormatFatigueAnalyzer.DEFAULT_STREAK,
            )
        }
        val summary = report.summary

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# format fatigue (T43) — format fatigue")
            echo()
            echo(
                "Accounts in plan: ${summary.accounts} · slots: ${summary.slots} · " +
                    "FAIL: ${summary.fails} · AVISO: ${summary.warnings}",
            )
            echo()
            if (report.findings.isNotEmpty()) {
                for (finding in report.findings) {
                    echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                }
            } else {
                echo("No visible plan (empty calendar).")
            }
        }

        if (gate) {
            if (summary.fails > 0) {
                echo()
                echo("GATE fatiga_formato: ${summary.fails} FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE fatiga_formato: OK (${summary.warnings} warnings)")
        }
    }

    /** slug → style of the official scripts (fallback: slug stem before the last dash). */
    private fun styleBySlug(payload: java.nio.file.Path): Map<String, String> {
        val guionesDir = payload.resolve("fabrica-guiones").resolve("guiones")
        if (!Files.isDirectory(guionesDir)) return emptyMap()
        val reader = LegacyScriptReader()
        val files = Files.list(guionesDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                .sorted()
                .toList()
        }
        val out = mutableMapOf<String, String>()
        for (file in files) {
            val slug = BibleLintService.slugOf(file.fileName.toString())
            val style = runCatching { reader.read(file).style }
                .getOrDefault("")
                .ifEmpty { slug.substringBeforeLast("-", slug) }
            out[slug] = style
        }
        return out
    }
}
