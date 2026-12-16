package com.rotalex.videostudio.core.domain

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnalysisDomainModelsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `pacing analysis defaults to an unmeasured high risk row`() {
        val analysis =
            PacingAnalysis(slug = "ep1")

        assertEquals("", analysis.account)
        assertEquals("", analysis.style)
        assertEquals(0, analysis.beats)
        assertEquals(0, analysis.hookWords)
        assertEquals(0.0, analysis.hookEstimatedS, 1e-9)
        assertEquals(0, analysis.score)
        assertEquals("high", analysis.risk)
        assertEquals(0, analysis.fails)
        assertEquals(0, analysis.warnings)
    }

    @Test
    fun `pacing report round-trips analyses by slug`() {
        val analysis =
            PacingAnalysis(slug = "ep1", score = 95, risk = "low")
        val summary =
            PacingSummary(scripts = 1, highRisk = 0, mediumRisk = 0, averageScore = 95.0, fails = 0, warnings = 0)
        val report =
            PacingReport(summary = summary, analyses = mapOf("ep1" to analysis), findings = emptyList())

        assertEquals(report, json.decodeFromString<PacingReport>(json.encodeToString(report)))
    }

    @Test
    fun `retention beat defaults to no window data`() {
        val beat =
            RetentionBeat()

        assertEquals("", beat.id)
        assertEquals("", beat.role)
        assertNull(beat.pctStart)
        assertNull(beat.pctEnd)
        assertNull(beat.dropPoints)
        assertEquals(0, beat.secondsWithData)
        val analysis =
            RetentionAnalysis(slug = "ep1", rows = 3, finalRetentionPct = 42.0, beats = listOf(beat))
        assertNull(analysis.worstBeatId)
        val summary =
            RetentionSummary(csvs = 1, analyzed = 1, fails = 0, warnings = 0)
        val report =
            RetentionReport(summary = summary, analyses = mapOf("ep1" to analysis), findings = emptyList())
        assertEquals(report, json.decodeFromString<RetentionReport>(json.encodeToString(report)))
    }

    @Test
    fun `series plan entries default topic slug and next episode`() {
        val episode =
            SeriesEpisodePlan(n = 1, state = "brief")
        assertEquals("", episode.topic)
        assertNull(episode.slug)
        val entry =
            SeriesPlanEntry(account = "demo", file = "series/demo.yml", episodes = listOf(episode))
        assertEquals("", entry.name)
        assertEquals("", entry.premise)
        assertNull(entry.nextEpisode)
        val match =
            SeriesMatch(episodeN = 2, overlap = 0.5)
        assertEquals("", match.seriesName)
        assertEquals("", match.account)
        val report =
            SeriesPlanReport(series = listOf(entry), findings = emptyList())
        assertEquals(report, json.decodeFromString<SeriesPlanReport>(json.encodeToString(report)))
    }

    @Test
    fun `usage summary is informative with zero findings by default`() {
        val summary =
            UsageSummary(
                packages = 1,
                ttsUniqueSyntheses = 5,
                ttsSeconds = 60.0,
                ttsAudioMb = 1.0,
                webQueriesPerRadar = 2,
                webSnapshots = 1,
                webRadarSearchesEstimated = 2,
                webVerifierRuns = 1,
                renderMp4s = 1,
                renderFrames = 90,
                renderMb = 4.0,
                derivativesMb = 0.5,
                platformMb = 5.5,
            )
        assertEquals(0, summary.fails)
        assertEquals(0, summary.warnings)
        val pkg =
            UsagePackage(
                slug = "ep1",
                beats = 5,
                uniqueSyntheses = 5,
                audioSeconds = 60.0,
                audioBytes = 1000,
                audioFiles = 5,
                renderFrames = 90,
                renderBytes = 2000,
                coversBytes = 100,
                covers = 1,
                postersBytes = 0,
                posters = 0,
                publishBytes = 50,
                publishFiles = 1,
            )
        val report =
            UsageReport(summary = summary, packages = listOf(pkg))
        assertEquals(report, json.decodeFromString<UsageReport>(json.encodeToString(report)))
    }

    @Test
    fun `vault item defaults to no sources and no reuse allowance`() {
        val item =
            VaultItem(account = "demo", type = "hook", text = "mira esto")
        assertTrue(item.sources.isEmpty())
        assertEquals(false, item.allowReuse)
        val source =
            VaultSource(slug = "ep1", origin = "ep1.yaml")
        val sourced =
            VaultItem(account = "demo", type = "hook", text = "mira esto", sources = listOf(source))
        val report =
            VaultReport(pieces = 1, reused = 0, findings = emptyList())
        assertEquals(1, sourced.sources.size)
        assertEquals(report, json.decodeFromString<VaultReport>(json.encodeToString(report)))
    }
}
