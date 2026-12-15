package com.rotalex.videostudio.core.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReportsDomainModelsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `board report omits every optional block by default`() {
        val matrix =
            MatrixData(accounts = 1, scripts = 2, current = listOf("ep1"), withoutPackage = listOf("ep2"))
        val report =
            BoardReport(
                matrix = matrix,
                series = emptyList(),
                protection = emptyMap(),
                metricsRows = 0,
                newLayer = emptyMap(),
                findings = emptyList(),
            )

        assertNull(report.data)
        assertNull(report.vault)
        assertNull(report.radar)
        assertNull(report.openFailures)
        assertNull(report.brollWithoutCue)
    }

    @Test
    fun `board report round-trips through json`() {
        val matrix =
            MatrixData(accounts = 1, scripts = 2, current = listOf("ep1"), withoutPackage = emptyList())
        val seriesEntry =
            SeriesBoardEntry(account = "demo", name = "Serie", episodes = listOf("ep1"))
        val vault =
            VaultData(pieces = 4, reused = 1)
        val radar =
            RadarData(snapshot = "radar-2026.json", ideas = 3)
        val finding =
            BoardFinding(severity = "FAIL", rule = "T-abierto-board", detail = "sin gate")
        val report =
            BoardReport(
                matrix = matrix,
                series = listOf(seriesEntry),
                data = mapOf("scripts" to 2),
                vault = vault,
                radar = radar,
                protection = mapOf("claims" to 1),
                brollWithoutCue = JsonPrimitive(2),
                metricsRows = 5,
                newLayer = mapOf("hooks" to 1),
                openFailures = mapOf("board" to 1),
                findings = listOf(finding),
            )

        assertEquals(report, json.decodeFromString<BoardReport>(json.encodeToString(report)))
    }

    @Test
    fun `manual tool defaults to an undocumented infrastructure entry`() {
        val tool =
            ManualTool(name = "doctor")

        assertEquals("", tool.tid)
        assertEquals("", tool.title)
        assertEquals("", tool.summary)
        assertTrue(tool.flags.isEmpty())
        assertEquals(false, tool.hasGate)
        val summary =
            ManualSummary(tools = 1, withGate = 0, fails = 0, warnings = 1)
        val report =
            ManualReport(summary = summary, tools = listOf(tool), findings = emptyList())
        assertEquals(report, json.decodeFromString<ManualReport>(json.encodeToString(report)))
    }

    @Test
    fun `word list defaults to no per-account whitelist`() {
        val entry =
            WordEntry(category = "clickbait", severity = "blocking", term = "viral", replacement = "")
        val list =
            WordList(entries = listOf(entry))

        assertTrue(list.whitelistByAccount.isEmpty())
        val finding =
            WordFinding(
                slug = "ep1",
                account = "demo",
                beat = "hook",
                field = "on_text",
                category = "clickbait",
                severity = "blocking",
                term = "viral",
                replacement = "",
                text = "hazte viral",
            )
        val report =
            WordLintReport(findings = listOf(finding), termCount = 12)
        assertEquals(report, json.decodeFromString<WordLintReport>(json.encodeToString(report)))
    }

    @Test
    fun `script validation round-trips its checks`() {
        val check =
            ScriptCheck(id = "cta", label = "CTA al cierre", ok = false, detail = "sin CTA")
        val validation =
            ScriptValidation(ok = false, style = "direct", duration = 12.5, checks = listOf(check))

        assertEquals(1, validation.checks.size)
        assertEquals(validation, json.decodeFromString<ScriptValidation>(json.encodeToString(validation)))
    }

    @Test
    fun `calendar entry defaults to unscheduled topicless placement`() {
        val entry =
            CalendarEntry(date = "2026-12-16", account = "demo", slug = "ep1")

        assertEquals("", entry.topic)
        assertEquals("", entry.folder)
        assertEquals(false, entry.kitReady)
        assertNull(entry.durationS)
        assertNull(entry.series)
        assertTrue(entry.schedules.isEmpty())
        val input =
            CalendarAccountInput(account = "demo")
        assertEquals("", input.schedule)
        val finding =
            CalendarFinding(severity = "AVISO", rule = "C1-horario", detail = "sin horario base")
        val report =
            CalendarReport(from = "2026-12-16", entries = listOf(entry), findings = listOf(finding))
        assertEquals(report, json.decodeFromString<CalendarReport>(json.encodeToString(report)))
    }

    @Test
    fun `tanda status report round-trips`() {
        val entry =
            TandaEntry(file = "ep1.yaml", slug = "ep1", detail = "sha match")
        val report =
            TandaStatusReport(
                upToDate = listOf(entry),
                pending = emptyList(),
                warnings = listOf("huerfano"),
            )

        assertEquals(report, json.decodeFromString<TandaStatusReport>(json.encodeToString(report)))
    }

    @Test
    fun `snapshot report round-trips findings and infos`() {
        val finding =
            SnapshotFinding(severity = "FAIL", rule = "S1-sin-snapshot", detail = "ep2 sin snapshot")
        val report =
            SnapshotReport(packages = 2, snapshots = 1, findings = listOf(finding))

        assertEquals(report, json.decodeFromString<SnapshotReport>(json.encodeToString(report)))
        val info =
            SnapshotInfo(name = "ep1.zip", ok = true, detail = "integros", sizeKb = 128)
        assertEquals(info, json.decodeFromString<SnapshotInfo>(json.encodeToString(info)))
    }

    @Test
    fun `legacy import result defaults to no warnings`() {
        val result =
            LegacyImportResult(accounts = emptyList())

        assertTrue(result.accounts.isEmpty())
        assertTrue(result.warnings.isEmpty())
    }
}
