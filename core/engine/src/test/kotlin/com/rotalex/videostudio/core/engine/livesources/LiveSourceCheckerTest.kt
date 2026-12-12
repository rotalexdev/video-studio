package com.rotalex.videostudio.core.engine.livesources

import com.rotalex.videostudio.core.domain.SourceClaimRef
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class LiveSourceCheckerTest {

    @TempDir
    lateinit var root: Path

    private fun fetcher(vararg outcomes: Pair<String, FetchOutcome>): HttpFetcher {
        val byUrl = outcomes.toMap()
        return HttpFetcher { url, _ -> byUrl[url] ?: FetchOutcome.NetworkError("no fake for $url") }
    }

    @Test
    fun `classify maps legacy code classes`() {
        val checker = LiveSourceChecker(fetcher(), timeoutSeconds = 1)
        assertEquals("dead", checker.classify(404))
        assertEquals("dead", checker.classify(410))
        assertEquals("inconclusive", checker.classify(403))
        assertEquals("inconclusive", checker.classify(429))
        assertEquals("inconclusive", checker.classify(999))
        assertEquals("alive", checker.classify(200))
        assertEquals("alive", checker.classify(204))
        assertEquals("redirects", checker.classify(301))
        assertEquals("inconclusive", checker.classify(500))
    }

    @Test
    fun `dead sources fail per claim and inconclusive warns per url`() {
        val checker = LiveSourceChecker(
            fetcher(
                "https://example.com/muerta" to FetchOutcome.HttpError(404),
                "https://example.com/viva" to FetchOutcome.Responded(200, "https://example.com/viva"),
                "https://example.com/bot" to FetchOutcome.HttpError(403),
                "https://example.com/moved" to FetchOutcome.Responded(301, "https://example.com/nueva"),
            ),
        )
        val refs = mapOf(
            "https://example.com/muerta" to listOf(SourceClaimRef("uno-acc-a", "b1")),
            "https://example.com/viva" to listOf(SourceClaimRef("uno-acc-a", "b2")),
            "https://example.com/bot" to listOf(SourceClaimRef("dos-acc-a", "b1")),
            "https://example.com/moved" to listOf(SourceClaimRef("dos-acc-a", "b2")),
        )

        val report = checker.check(refs)

        assertEquals(4, report.checkedUrls)
        assertEquals(1, report.dead)
        assertEquals(1, report.alive)
        assertEquals(1, report.inconclusive)
        val dead = report.findings.single { it.rule == "V1-fuente-muerta" }
        assertEquals("FAIL", dead.severity)
        assertTrue(dead.detail.contains("uno-acc-a/b1"), dead.detail)
        assertTrue(dead.detail.contains("DOUBTFUL"), dead.detail)
        val v2 = report.findings.single { it.rule == "V2-no-verificada" }
        assertEquals("AVISO", v2.severity)
        val moved = report.results.single { it.url.endsWith("moved") }
        assertEquals("redirects", moved.kind)
        assertTrue(moved.detail.contains("https://example.com/nueva"), moved.detail)
    }

    @Test
    fun `no urls warns V0 and network errors classify no-network`() {
        val empty = LiveSourceChecker(fetcher()).check(emptyMap())
        assertEquals(listOf("V0-sin-fuentes"), empty.findings.map { it.rule })

        val checker = LiveSourceChecker(
            fetcher("https://example.com/x" to FetchOutcome.NetworkError("timeout")),
        )
        val report = checker.check(mapOf("https://example.com/x" to listOf(SourceClaimRef("s", "b"))))
        assertEquals("no-network", report.results.single().kind)
        assertEquals(1, report.inconclusive)
        assertTrue(report.findings.any { it.rule == "V2-no-verificada" })
    }

    @Test
    fun `collectUrls reads Kotlin and legacy report shapes`() {
        val dir = root.resolve("reportes")
        Files.createDirectories(dir)
        Files.writeString(
            dir.resolve("verificacion-uno-acc-a.json"),
            """{"slug": "uno-acc-a", "claims": [{"beat": "b1", "sources": [{"url": "https://a.example/1"}]}]}""",
        )
        Files.writeString(
            dir.resolve("verificacion-dos-acc-a.json"),
            """{"slug": "dos-acc-a", "claims": [{"beat": "b2", "fuentes": [{"url": "https://b.example/2"}]}]}""",
        )
        Files.writeString(dir.resolve("verificacion-roto.json"), "{roto")
        val files = Files.list(dir).use { stream -> stream.sorted().toList() }

        val urls = LiveSourceChecker(fetcher()).collectUrls(files)

        assertEquals(listOf("https://a.example/1", "https://b.example/2"), urls.keys.toList())
        assertEquals("uno-acc-a", urls.getValue("https://a.example/1").single().slug)
    }
}
