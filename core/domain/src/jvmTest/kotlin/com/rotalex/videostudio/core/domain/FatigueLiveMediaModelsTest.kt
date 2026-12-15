package com.rotalex.videostudio.core.domain

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FatigueLiveMediaModelsTest {
    private val reportJson =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `format fatigue report round-trips summary and findings`() {
        val finding =
            FormatFatigueFinding(severity = "AVISO", rule = "F2-racha", detail = "3 slots directos")
        val summary =
            FormatFatigueSummary(accounts = 1, slots = 7, fails = 0, warnings = 1)
        val report =
            FormatFatigueReport(summary = summary, findings = listOf(finding))

        assertEquals(report, reportJson.decodeFromString<FormatFatigueReport>(reportJson.encodeToString(report)))
    }

    @Test
    fun `identity report round-trips findings`() {
        val finding =
            IdentityFinding(account = "demo", severity = "FAIL", rule = "C4-color-pack", detail = "sin pack")
        val report =
            IdentityReport(findings = listOf(finding))

        assertEquals(report, reportJson.decodeFromString<IdentityReport>(reportJson.encodeToString(report)))
    }

    @Test
    fun `live sources default to no claims results or findings`() {
        val result =
            LiveSourceResult(url = "https://example.com/fuente", kind = "web", detail = "ok")
        assertTrue(result.claims.isEmpty())
        val sources =
            LiveSourcesReport(checkedUrls = 1, dead = 0, alive = 1, inconclusive = 0)
        assertTrue(sources.results.isEmpty())
        assertTrue(sources.findings.isEmpty())
        val handles =
            HandleReport(accounts = 1, queries = 0, taken = 0, free = 0, inconclusive = 0)
        assertTrue(handles.results.isEmpty())
        assertTrue(handles.findings.isEmpty())
        val full =
            LiveSourcesReport(
                checkedUrls = 1,
                dead = 0,
                alive = 1,
                inconclusive = 0,
                results = listOf(result),
            )
        assertEquals(full, reportJson.decodeFromString<LiveSourcesReport>(reportJson.encodeToString(full)))
    }

    @Test
    fun `media kit report defaults to no pdfs or findings`() {
        val report =
            MediaKitReport()

        assertTrue(report.pdfs.isEmpty())
        assertTrue(report.findings.isEmpty())
        val finding =
            MediaKitFinding(severity = "AVISO", rule = "M1-sin-bio", detail = "sin bio")
        val full =
            MediaKitReport(pdfs = listOf("demo.pdf"), findings = listOf(finding))
        assertEquals(full, reportJson.decodeFromString<MediaKitReport>(reportJson.encodeToString(full)))
    }

    @Test
    fun `optimization group defaults suggestions to null`() {
        val group =
            OptimizationGroup(
                account = "demo",
                platform = "tiktok",
                rows = 3,
                avgViews = 1000.0,
                avgRetention = 0.5,
                bestSlug = "ep1",
                bestRetention = 0.7,
                worstSlug = "ep2",
                worstRetention = 0.3,
            )

        assertNull(group.suggestedHashtags)
        assertNull(group.suggestedHour)
        val summary =
            OptimizationSummary(rows = 3, groups = 1, suggestions = 0, fails = 0, warnings = 0)
        val report =
            OptimizationReport(summary = summary, groups = listOf(group), findings = emptyList())
        assertEquals(report, reportJson.decodeFromString<OptimizationReport>(reportJson.encodeToString(report)))
    }
}
