package com.rotalex.videostudio.core.domain

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MoreReportsDomainModelsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `ab hook check defaults to a passing empty verdict`() {
        val check =
            AbHookCheck()

        assertTrue(check.blockingTerms.isEmpty())
        assertTrue(check.forbiddenPhrases.isEmpty())
        assertTrue(check.avoidedVocab.isEmpty())
        assertEquals(true, check.lengthOk)
        assertEquals(0, check.words)
        assertEquals(true, check.ok)
    }

    @Test
    fun `ab experiment defaults to no account original or variants`() {
        val variant =
            AbHookVariant(text = "nuevo hook", origin = "ep2", checks = AbHookCheck())
        assertEquals(false, variant.crossVoice)
        val experiment =
            AbExperiment(slug = "ep1")

        assertEquals("", experiment.account)
        assertEquals("", experiment.original)
        assertTrue(experiment.variants.isEmpty())
        val summary =
            AbSummary(scripts = 1, withVariants = 1, totalVariants = 1)
        val report =
            AbReport(summary = summary, experiments = listOf(experiment), findings = emptyList())
        assertEquals(report, json.decodeFromString<AbReport>(json.encodeToString(report)))
    }

    @Test
    fun `adaptation review and feasibility carry empty defaults`() {
        val review =
            BeatReview(beatId = "hook")
        assertTrue(review.flags.isEmpty())
        assertTrue(review.blockingTerms.isEmpty())
        assertTrue(review.avoidedVocab.isEmpty())
        assertTrue(review.forbiddenPhrases.isEmpty())
        val feasibility =
            AdaptationFeasibility(
                origin = "ep1",
                originAccount = "demo",
                destination = "ep1",
                beats = 5,
                beatsToReview = 1,
                destinationCtaAvailable = false,
                verdict = "needs-review",
            )
        assertEquals("", feasibility.destinationCtaText)
        val summary =
            AdaptationSummary(pairs = 1, clean = 0, needsReview = 1, written = 0, fails = 0, warnings = 0)
        val report =
            AdaptationReport(
                summary = summary,
                feasibility = listOf(feasibility),
                writtenFiles = emptyList(),
                findings = emptyList(),
            )
        assertEquals(report, json.decodeFromString<AdaptationReport>(json.encodeToString(report)))
    }

    @Test
    fun `bio episode defaults to an unnumbered placeholder`() {
        val episode =
            BioEpisode()

        assertEquals(0, episode.n)
        assertEquals("", episode.topic)
        assertNull(episode.slug)
        assertEquals(false, episode.currentPackage)
        val finding =
            BioFinding(severity = "FAIL", rule = "B3-seed", detail = "sin seed")
        val report =
            BioReport(accounts = listOf("demo"), findings = listOf(finding))
        assertEquals(report, json.decodeFromString<BioReport>(json.encodeToString(report)))
    }

    @Test
    fun `broll defaults leave suggestions and shopping list empty`() {
        val suggestion =
            BrollSuggestion(origin = "ep1")
        assertTrue(suggestion.searchTerms.isEmpty())
        assertEquals("", suggestion.note)
        assertTrue(suggestion.avoid.isEmpty())
        val row =
            BrollBeatRow(script = "ep1.yaml", beat = "dato", defined = false)
        assertEquals("", row.role)
        assertEquals("", row.currentCue)
        assertNull(row.durationS)
        assertNull(row.suggestion)
        val report =
            BrollReport(
                totalBeats = 1,
                defined = 0,
                coveragePct = 0.0,
                pending = listOf(row),
                rows = listOf(row),
            )
        assertTrue(report.shoppingList.isEmpty())
        assertEquals(report, json.decodeFromString<BrollReport>(json.encodeToString(report)))
    }

    @Test
    fun `campaign defaults to no cta topic slots or note`() {
        val episode =
            CampaignEpisode(date = "2026-12-16", slug = "ep1")
        assertEquals("", episode.topic)
        assertEquals("", episode.series)
        assertNull(episode.ep)
        assertTrue(episode.schedules.isEmpty())
        val campaign =
            Campaign(account = "demo", week = "2026-W51")
        assertEquals("", campaign.fixedCta)
        assertNull(campaign.weeklyTopic)
        assertTrue(campaign.episodes.isEmpty())
        assertEquals(0, campaign.slots)
        assertNull(campaign.note)
        val report =
            CampaignReport(week = "2026-W51", campaigns = listOf(campaign), findings = emptyList())
        assertEquals(report, json.decodeFromString<CampaignReport>(json.encodeToString(report)))
    }

    @Test
    fun `collision report defaults to the legacy thresholds`() {
        val pair =
            CollisionPair(a = "ep1", b = "ep2", sim = 0.61, via = "tema")
        assertEquals("", pair.accountA)
        assertEquals("", pair.accountB)
        val report =
            CollisionReport()

        assertTrue(report.pairs.isEmpty())
        assertTrue(report.clashes.isEmpty())
        assertTrue(report.warnings.isEmpty())
        assertEquals(0.42, report.warningThreshold, 1e-9)
        assertEquals(0.55, report.clashThreshold, 1e-9)
        val full =
            CollisionReport(pairs = listOf(pair), clashes = listOf(pair))
        assertEquals(full, json.decodeFromString<CollisionReport>(json.encodeToString(full)))
    }

    @Test
    fun `dub build and plan carry empty language defaults`() {
        val build =
            DubBuildResult(outputFile = "out.yaml", beats = 5, language = "en", baseSha256 = "abc")
        assertTrue(build.warnings.isEmpty())
        val plan =
            DubSlugPlan(slug = "ep1", state = "below-threshold")
        assertNull(plan.score)
        assertNull(plan.rows)
        assertTrue(plan.currentLanguages.isEmpty())
        assertTrue(plan.proposedLanguages.isEmpty())
        val score =
            DubScore(retProm = 0.5, viewsProm = 1000.0, score = 0.7, rows = 3)
        assertEquals(score, json.decodeFromString<DubScore>(json.encodeToString(score)))
        val report =
            DubPlanReport(
                threshold = 0.6,
                candidates = listOf("ep1"),
                plan = listOf(plan),
                findings = emptyList(),
            )
        assertEquals(report, json.decodeFromString<DubPlanReport>(json.encodeToString(report)))
    }
}
