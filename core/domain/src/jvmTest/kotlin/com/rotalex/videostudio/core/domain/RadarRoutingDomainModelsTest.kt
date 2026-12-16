package com.rotalex.videostudio.core.domain

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RadarRoutingDomainModelsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `radar metric row defaults counts to zero`() {
        val row =
            RadarMetricRow(slug = "ep1")

        assertEquals("", row.date)
        assertEquals("", row.platform)
        assertEquals("", row.source)
        assertEquals(0, row.views)
        assertEquals(0.0, row.retentionPct, 1e-9)
    }

    @Test
    fun `radar report defaults to version one without recommendations`() {
        val combo =
            RadarCombo(format = "direct", account = "demo", score = 12.0)
        assertTrue(combo.slugs.isEmpty())
        val slugScore =
            RadarSlugScore(
                slug = "ep1",
                format = "direct",
                account = "demo",
                score = 12.0,
                views = 100,
                rows = 1,
                avgRetentionPct = 50.0,
            )
        val report =
            RadarReport(rows = 1, slugs = listOf(slugScore), combos = listOf(combo))
        assertEquals(1, report.version)
        assertTrue(report.recommendations.isEmpty())
        assertEquals("", report.note)
        assertEquals(report, json.decodeFromString<RadarReport>(json.encodeToString(report)))
    }

    @Test
    fun `radar topic idea defaults to an unscored bare title`() {
        val idea =
            RadarTopicIdea(title = "ahorro semanal")

        assertEquals("", idea.snippet)
        assertEquals("", idea.url)
        assertEquals("", idea.host)
        assertEquals("", idea.account)
        assertEquals(0, idea.score)
        val report =
            RadarTopicsReport(date = "2026-12-16", searches = 1)
        assertTrue(report.ideas.isEmpty())
        assertEquals(report, json.decodeFromString<RadarTopicsReport>(json.encodeToString(report)))
    }

    @Test
    fun `routed idea defaults to an untaken pool suggestion`() {
        val idea =
            RoutedIdea(title = "idea uno", destinationType = "pool")

        assertEquals("", idea.host)
        assertEquals(0.0, idea.score, 1e-9)
        assertEquals(false, idea.taken)
        assertNull(idea.seriesId)
        assertNull(idea.episodeN)
        assertNull(idea.slug)
        val report =
            RoutingReport(
                ideas = listOf(idea),
                epCount = 0,
                reinforcementCount = 0,
                poolCount = 1,
                findings = emptyList(),
            )
        assertNull(report.snapshot)
        assertEquals(report, json.decodeFromString<RoutingReport>(json.encodeToString(report)))
    }

    @Test
    fun `skill diff is in sync only when every side is empty`() {
        val clean =
            SkillDiff(name = "demo")
        assertTrue(clean.inSync)
        assertEquals(0, clean.identical)
        val zipOnly =
            SkillDiff(name = "demo", onlyInZip = listOf("a.txt"))
        assertEquals(false, zipOnly.inSync)
        val changed =
            SkillDiff(name = "demo", different = listOf("b.txt"))
        assertEquals(false, changed.inSync)
        val report =
            SkillsReport(diffs = listOf(clean))
        assertTrue(report.skipped.isEmpty())
        assertEquals(report, json.decodeFromString<SkillsReport>(json.encodeToString(report)))
    }

    @Test
    fun `bundle report defaults sections to empty`() {
        val report =
            BundleReport(file = "bundle.zip", entries = 3, totalBytes = 99)

        assertTrue(report.sections.isEmpty())
        assertEquals(report, json.decodeFromString<BundleReport>(json.encodeToString(report)))
    }

    @Test
    fun `claim verification defaults to no nums sources or note`() {
        val source =
            ClaimSource(url = "https://example.com", title = "Fuente")
        assertEquals("", source.snippet)
        val claim =
            ClaimVerification(beat = "dato", voice = "92% ahorra", state = "CONFIRMED")
        assertTrue(claim.nums.isEmpty())
        assertTrue(claim.sources.isEmpty())
        assertEquals("", claim.note)
        val report =
            ClaimScriptReport(slug = "ep1")
        assertTrue(report.claims.isEmpty())
        val full =
            ClaimScriptReport(slug = "ep1", claims = listOf(claim.copy(sources = listOf(source))))
        assertEquals(full, json.decodeFromString<ClaimScriptReport>(json.encodeToString(full)))
    }

    @Test
    fun `voice probe row defaults to an unmeasured row`() {
        val row =
            VoiceProbeRow(account = "demo")

        assertEquals("", row.voiceId)
        assertEquals(0.0, row.speed, 1e-9)
        assertNull(row.durationS)
        assertEquals("", row.state)
        assertNull(row.asrOverlap)
        assertEquals("", row.asrText)
    }

    @Test
    fun `playbook report defaults findings to empty`() {
        val report =
            PlaybookReport(accounts = listOf("demo"), types = listOf("hook"), written = true)

        assertTrue(report.findings.isEmpty())
        assertEquals(report, json.decodeFromString<PlaybookReport>(json.encodeToString(report)))
    }

    @Test
    fun `poster kinds map to their legacy file names`() {
        assertEquals("cover-stat.png", PosterKind.STATEMENT.fileName)
        assertEquals("endcard-follow.png", PosterKind.ENDCARD_FOLLOW.fileName)
        assertEquals("cover-statement.png", PosterKind.COVER_STATEMENT.fileName)
        assertEquals("cover-question.png", PosterKind.COVER_QUESTION.fileName)
        assertEquals("stat-hero.png", PosterKind.STAT_HERO.fileName)
        assertEquals("quote-poster.png", PosterKind.QUOTE_POSTER.fileName)
        assertEquals("endcard-list.png", PosterKind.ENDCARD_LIST.fileName)
        val result =
            PosterResult(kind = PosterKind.STAT_HERO, path = "pkg/stat-hero.png", width = 1080, height = 1920)
        assertEquals(result, json.decodeFromString<PosterResult>(json.encodeToString(result)))
    }
}
