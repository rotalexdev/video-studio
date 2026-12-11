package com.rotalex.videostudio.core.engine.fatigue

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class FormatFatigueAnalyzerTest {

    @TempDir
    lateinit var root: Path

    private val analyzer = FormatFatigueAnalyzer()

    private val styles = mapOf(
        "a1-acc-a" to "story-turn",
        "a2-acc-a" to "story-turn",
        "a3-acc-a" to "story-turn",
        "b1-acc-a" to "myth-tear",
        "b2-acc-a" to "method-steps",
        "c1-acc-b" to "stat-rush",
        "c2-acc-b" to "stat-rush",
    )

    private fun slot(date: String, account: String, slug: String) =
        FatigueSlot(date = date, account = account, slug = slug)

    @Test
    fun `monotone week and streak and stagnation warn together`() {
        // 2026-11-23 is a Monday; three story-turn slots Mon-Wed.
        val report = analyzer.analyze(
            slots = listOf(
                slot("2026-11-23", "acc-a", "a1-acc-a"),
                slot("2026-11-24", "acc-a", "a2-acc-a"),
                slot("2026-11-25", "acc-a", "a3-acc-a"),
            ),
            styleBySlug = styles,
        )

        assertEquals(
            listOf("F1-semana-monotona", "F2-racha", "F3-estancamiento"),
            report.findings.map { it.rule },
        )
        assertTrue(report.findings.all { it.severity == "AVISO" })
        val streak = report.findings[1]
        assertTrue(streak.detail.contains("3 videos in a row of story-turn"), streak.detail)
        // Palette offers the styles this account did not use.
        assertTrue(streak.detail.contains("myth-tear"), streak.detail)
        assertTrue(streak.detail.contains("method-steps"), streak.detail)
        assertEquals(1, report.summary.accounts)
        assertEquals(3, report.summary.slots)
    }

    @Test
    fun `healthy rotation reports F4 only`() {
        val report = analyzer.analyze(
            slots = listOf(
                slot("2026-11-23", "acc-a", "a1-acc-a"),
                slot("2026-11-30", "acc-a", "b1-acc-a"),
                slot("2026-12-07", "acc-a", "b2-acc-a"),
            ),
            styleBySlug = styles,
        )

        assertEquals(listOf("F4-rotacion-sana"), report.findings.map { it.rule })
        assertEquals(0, report.summary.fails)
        assertEquals(1, report.summary.warnings)
    }

    @Test
    fun `same style in different weeks does not trigger F1 but streak still applies`() {
        val report = analyzer.analyze(
            slots = listOf(
                slot("2026-11-23", "acc-b", "c1-acc-b"),
                slot("2026-11-30", "acc-b", "c2-acc-b"),
                slot("2026-12-07", "acc-b", "c1-acc-b"),
            ),
            styleBySlug = styles,
        )

        assertEquals(
            listOf("F2-racha", "F3-estancamiento"),
            report.findings.map { it.rule },
        )
    }

    @Test
    fun `custom streak threshold gates F2`() {
        val slots = listOf(
            slot("2026-11-23", "acc-a", "a1-acc-a"),
            slot("2026-11-24", "acc-a", "a2-acc-a"),
            slot("2026-11-25", "acc-a", "a3-acc-a"),
        )

        val strict = analyzer.analyze(slots, styles, streak = 4)
        assertTrue(strict.findings.none { it.rule == "F2-racha" }, strict.findings.toString())

        val loose = analyzer.analyze(slots, styles, streak = 2)
        assertTrue(loose.findings.any { it.rule == "F2-racha" })
    }

    @Test
    fun `unknown slug counts with the placeholder style`() {
        val report = analyzer.analyze(
            slots = listOf(
                slot("2026-11-23", "acc-a", "desconocido-acc-a"),
                slot("2026-11-24", "acc-a", "otro-acc-a"),
            ),
            styleBySlug = styles,
        )

        val f1 = report.findings.single()
        assertEquals("F1-semana-monotona", f1.rule)
        assertTrue(f1.detail.contains("all are ?"), f1.detail)
    }

    @Test
    fun `empty plan yields no findings`() {
        val report = analyzer.analyze(emptyList(), styles)
        assertTrue(report.findings.isEmpty())
        assertEquals(0, report.summary.accounts)
        assertEquals(0, report.summary.slots)
    }

    @Test
    fun `monday of a date is its ISO week start`() {
        assertEquals("2026-11-23", FormatFatigueAnalyzer.mondayOf("2026-11-23"))
        assertEquals("2026-11-23", FormatFatigueAnalyzer.mondayOf("2026-11-29"))
        assertEquals("2026-11-30", FormatFatigueAnalyzer.mondayOf("2026-11-30"))
        assertEquals("no-date", FormatFatigueAnalyzer.mondayOf("no-date"))
    }

    @Test
    fun `calendar reader accepts legacy and Kotlin shapes`() {
        val reportes = root.resolve("fabrica-guiones/reportes")
        Files.createDirectories(reportes)
        val file = reportes.resolve("calendario.json")

        Files.writeString(
            file,
            """{"plan": [{"fecha": "2026-11-23", "cuenta": "acc-a", "slug": "a1-acc-a"}]}""",
        )
        val legacy = FormatFatigueAnalyzer.readCalendar(file) as CalendarRead.Found
        assertEquals(
            listOf(FatigueSlot("2026-11-23", "acc-a", "a1-acc-a")),
            legacy.slots,
        )

        Files.writeString(
            file,
            """{"entries": [{"date": "2026-11-24", "account": "acc-b", "slug": "c1-acc-b"}]}""",
        )
        val kotlin = FormatFatigueAnalyzer.readCalendar(file) as CalendarRead.Found
        assertEquals(
            listOf(FatigueSlot("2026-11-24", "acc-b", "c1-acc-b")),
            kotlin.slots,
        )
    }

    @Test
    fun `calendar reader distinguishes missing and broken files`() {
        val missing = FormatFatigueAnalyzer.readCalendar(root.resolve("nope.json"))
        assertEquals(CalendarRead.Missing, missing)

        val reportes = root.resolve("fabrica-guiones/reportes")
        Files.createDirectories(reportes)
        val broken = reportes.resolve("calendario.json")
        Files.writeString(broken, "{roto")
        assertEquals(CalendarRead.Broken, FormatFatigueAnalyzer.readCalendar(broken))

        val missingReport = analyzer.missingCalendarReport()
        assertEquals("F0-sin-calendario", missingReport.findings.single().rule)
        assertEquals("FAIL", missingReport.findings.single().severity)
        assertEquals(1, missingReport.summary.fails)

        val brokenReport = analyzer.brokenCalendarReport()
        assertEquals("F0-calendario-roto", brokenReport.findings.single().rule)
    }
}
