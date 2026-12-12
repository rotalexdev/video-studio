package com.rotalex.videostudio.core.engine.livesources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HandleCheckerTest {

    private fun fetcher(vararg outcomes: Pair<String, FetchOutcome>): HttpFetcher {
        val byUrl = outcomes.toMap()
        return HttpFetcher { url, _ -> byUrl[url] ?: FetchOutcome.NetworkError("no fake for $url") }
    }

    private fun checkerFor(vararg outcomes: Pair<String, FetchOutcome>): HandleChecker =
        HandleChecker(fetcher(*outcomes))

    @Test
    fun `404 means free probable on any platform`() {
        val (state, evidence) = checkerFor().classify(
            "tiktok",
            FetchOutcome.HttpError(404),
        )
        assertEquals("free-probable", state)
        assertTrue(evidence.contains("404"), evidence)
    }

    @Test
    fun `anti-bot codes are inconclusive not evidence`() {
        val checker = checkerFor()
        for (code in listOf(403, 429, 999)) {
            val (state, _) = checker.classify("instagram", FetchOutcome.HttpError(code))
            assertEquals("inconclusive", state, "code $code")
        }
        val (networkState, _) = checker.classify("youtube", FetchOutcome.NetworkError("timeout"))
        assertEquals("no-network", networkState)
    }

    @Test
    fun `soft 404 pages with 200 mean free probable`() {
        val checker = checkerFor()
        val (igState, _) = checker.classify(
            "instagram",
            FetchOutcome.Responded(200, "https://www.instagram.com/x/", body = "Sorry, this page isn't available right now"),
        )
        assertEquals("free-probable", igState)

        val (ttState, _) = checker.classify(
            "tiktok",
            FetchOutcome.Responded(200, "https://www.tiktok.com/@x", body = "Couldn't find this account"),
        )
        assertEquals("free-probable", ttState)
    }

    @Test
    fun `instagram login wall is inconclusive and real profiles are taken`() {
        val checker = checkerFor()
        val (loginState, _) = checker.classify(
            "instagram",
            FetchOutcome.Responded(200, "https://www.instagram.com/x/", body = "<html>… Sign up …</html>"),
        )
        assertEquals("inconclusive", loginState)

        val (takenState, _) = checker.classify(
            "tiktok",
            FetchOutcome.Responded(200, "https://www.tiktok.com/@x", body = "<html>profile content</html>"),
        )
        assertEquals("taken-probable", takenState)
    }

    @Test
    fun `check aggregates findings and strips leading at signs`() {
        val checker = checkerFor(
            "https://www.tiktok.com/@acc_a" to FetchOutcome.HttpError(404),
            "https://www.instagram.com/acc_a/" to FetchOutcome.HttpError(403),
            "https://www.youtube.com/@acc_a" to FetchOutcome.Responded(200, "u", body = "channel videos here"),
        )
        val report = checker.check(mapOf("acc-a" to "@acc_a", "acc-b" to ""))

        assertEquals(1, report.accounts)
        assertEquals(3, report.queries)
        assertEquals(1, report.free)
        assertEquals(1, report.taken)
        assertEquals(1, report.inconclusive)
        assertTrue(report.findings.any { it.rule == "H1-sin-handle" && it.severity == "FAIL" })
        assertTrue(report.findings.any { it.rule == "H2-libre" })
        assertTrue(report.findings.any { it.rule == "H3-ocupado" })
        assertTrue(report.results.all { it.handle == "acc_a" })
    }

    @Test
    fun `empty bios warn H0`() {
        val report = checkerFor().check(emptyMap())
        assertEquals(listOf("H0-sin-bios"), report.findings.map { it.rule })
        assertEquals(0, report.queries)
    }
}
