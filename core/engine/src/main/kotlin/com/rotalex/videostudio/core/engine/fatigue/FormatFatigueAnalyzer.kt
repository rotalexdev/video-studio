package com.rotalex.videostudio.core.engine.fatigue

import com.rotalex.videostudio.core.domain.FormatFatigueFinding
import com.rotalex.videostudio.core.domain.FormatFatigueReport
import com.rotalex.videostudio.core.domain.FormatFatigueSummary
import java.nio.file.Files
import java.nio.file.Path
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * One planned publication slot as the fatigue detector consumes it.
 */
data class FatigueSlot(
    val date: String,
    val account: String,
    val slug: String,
)

/**
 * Outcome of reading a calendar report file.
 */
sealed class CalendarRead {
    /** Entries read (possibly empty when the plan is empty). */
    data class Found(val slots: List<FatigueSlot>) : CalendarRead()

    /** The calendar file does not exist. */
    object Missing : CalendarRead()

    /** The calendar file exists but is not readable JSON of a known shape. */
    object Broken : CalendarRead()
}

/**
 * Format fatigue detector (legacy T43): flags when one account repeats
 * the same style too much — a monotone week (F1), a long consecutive
 * streak (F2) or a single-style plan (F3) — and reports a healthy
 * rotation (F4) when the visible plan has none of those. Fatigue is
 * editorial advice, never breakage: only a missing or unreadable
 * calendar fails (F0).
 */
class FormatFatigueAnalyzer {

    fun analyze(
        slots: List<FatigueSlot>,
        styleBySlug: Map<String, String>,
        streak: Int = DEFAULT_STREAK,
    ): FormatFatigueReport {
        val findings = mutableListOf<FormatFatigueFinding>()
        fun warning(rule: String, detail: String) {
            findings += FormatFatigueFinding(severity = "AVISO", rule = rule, detail = detail)
        }

        val byAccount = slots
            .filter { it.slug.isNotBlank() && it.account.isNotBlank() }
            .groupBy { it.account }
            .toSortedMap()

        for ((account, accountSlots) in byAccount) {
            val sorted = accountSlots.sortedBy { it.date }
                .map { slot -> slot.date to (styleBySlug[slot.slug] ?: "?") }

            // F1: monotone week — same style in 2+ videos of one ISO week.
            val byWeek = sorted.groupBy { (date, _) -> mondayOf(date) }
            for ((week, weekSlots) in byWeek.entries.sortedBy { it.key }) {
                val styles = weekSlots.map { it.second }
                if (styles.size >= 2 && styles.toSet().size == 1) {
                    warning(
                        "F1-semana-monotona",
                        "$account week of $week: ${styles.size} videos and all are ${styles.first()} " +
                            "— rotate format (the matrix has 6 styles)",
                    )
                }
            }

            // F2: long consecutive streak of one style.
            var run = 1
            var bestRun = 1
            var bestStyle: String? = null
            for (index in 1 until sorted.size) {
                if (sorted[index].second == sorted[index - 1].second) {
                    run++
                    if (run > bestRun) {
                        bestRun = run
                        bestStyle = sorted[index].second
                    }
                } else {
                    run = 1
                }
            }
            if (bestRun >= streak) {
                val usedStyles = sorted.map { it.second }.toSet()
                val palette = (styleBySlug.values.toSet() - usedStyles).sorted()
                warning(
                    "F2-racha",
                    "$account: $bestRun videos in a row of $bestStyle — styles available to rotate: " +
                        (palette.joinToString(", ").ifEmpty { "(none unused)" }),
                )
            }

            // F3: single-style stagnation.
            val distinctStyles = sorted.map { it.second }.toSet()
            if (sorted.size >= 3 && distinctStyles.size == 1) {
                warning(
                    "F3-estancamiento",
                    "$account: ${sorted.size} planned videos and all are ${sorted.first().second} " +
                        "— a single format wears out; mix styles in the next batch",
                )
            }
        }

        if (slots.isNotEmpty() && findings.isEmpty()) {
            warning(
                "F4-rotacion-sana",
                "the rotation of styles in the visible plan is healthy " +
                    "(no monotone weeks or streaks)",
            )
        }

        val fails = findings.count { it.severity == "FAIL" }
        return FormatFatigueReport(
            summary = FormatFatigueSummary(
                accounts = byAccount.size,
                slots = slots.size,
                fails = fails,
                warnings = findings.size - fails,
            ),
            findings = findings,
        )
    }

    /** The F0 report for a missing or unreadable calendar file. */
    fun missingCalendarReport(): FormatFatigueReport = f0Report(
        rule = "F0-sin-calendario",
        detail = "reportes/calendario.json does not exist — run calendar (T23) first",
    )

    fun brokenCalendarReport(): FormatFatigueReport = f0Report(
        rule = "F0-calendario-roto",
        detail = "reportes/calendario.json: unreadable JSON",
    )

    private fun f0Report(rule: String, detail: String): FormatFatigueReport =
        FormatFatigueReport(
            summary = FormatFatigueSummary(accounts = 0, slots = 0, fails = 1, warnings = 0),
            findings = listOf(
                FormatFatigueFinding(severity = "FAIL", rule = rule, detail = detail),
            ),
        )

    companion object {
        const val DEFAULT_STREAK = 3

        /** Path of the calendar report inside a payload. */
        fun calendarFile(payloadRoot: Path): Path =
            payloadRoot.resolve("fabrica-guiones").resolve("reportes").resolve("calendario.json")

        /**
         * Reads a calendar report accepting both shapes: the legacy
         * `{plan: [{fecha, cuenta, slug}]}` and the Kotlin calendar
         * command output `{entries: [{date, account, slug}]}`.
         */
        fun readCalendar(file: Path): CalendarRead {
            if (!Files.isRegularFile(file)) return CalendarRead.Missing
            val root = runCatching {
                Json.parseToJsonElement(Files.readString(file)) as? JsonObject
            }.getOrNull() ?: return CalendarRead.Broken
            val plan = root["plan"] ?: root["entries"] ?: return CalendarRead.Found(emptyList())
            val slots = mutableListOf<FatigueSlot>()
            val array = plan as? kotlinx.serialization.json.JsonArray ?: return CalendarRead.Broken
            for (element in array) {
                val obj = element as? JsonObject ?: continue
                val slug = obj.stringField("slug") ?: continue
                val account = obj.stringField("cuenta") ?: obj.stringField("account") ?: continue
                val date = obj.stringField("fecha") ?: obj.stringField("date") ?: continue
                slots += FatigueSlot(date = date, account = account, slug = slug)
            }
            return CalendarRead.Found(slots)
        }

        /** The Monday of the ISO week containing an ISO date; the date itself when unparsable. */
        fun mondayOf(isoDate: String): String {
            val date = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return isoDate
            return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
        }

        private fun JsonObject.stringField(name: String): String? =
            ((this[name]) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }
}
