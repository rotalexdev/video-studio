package com.rotalex.videostudio.core.engine.router

import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class IdeaRouterTest {

    @TempDir
    lateinit var root: Path

    private val router = IdeaRouter()

    private fun tokens(text: String): Set<String> =
        SeriesPlanner.contentTokens(text).toSet()

    private fun idea(title: String, snippet: String = "") =
        RadarIdeaInput(title = title, snippet = snippet, host = "example.com")

    private fun episode(
        topic: String,
        angle: String = "",
        taken: Boolean = false,
        n: Int = 2,
    ) = EpisodeDestination(
        seriesId = "rutina",
        seriesName = "Rutina diaria",
        account = "acc-a",
        n = n,
        topic = topic,
        taken = taken,
        tokens = tokens("$topic $angle"),
    )

    private fun script(topic: String, hook: String = "") = ScriptDestination(
        slug = "guion-acc-a",
        account = "acc-a",
        topic = topic,
        tokens = tokens("$topic $hook"),
    )

    @Test
    fun `jaccard is symmetric and zero on empty sides`() {
        val a = setOf("alpha", "beta", "gamma")
        val b = setOf("beta", "gamma", "delta")
        assertEquals(0.5, IdeaRouter.jaccard(a, b))
        assertEquals(0.5, IdeaRouter.jaccard(b, a))
        assertEquals(0.0, IdeaRouter.jaccard(emptySet(), b))
        assertEquals(1.0, IdeaRouter.jaccard(a, a))
    }

    @Test
    fun `idea matching an episode routes to ep with rounded score`() {
        // Idea tokens {alpha,beta,gamma,delta}; episode {alpha,beta,gamma,extra}
        // Jaccard = 3/5 = 0.6 >= 0.22.
        val routed = router.route(
            ideas = listOf(idea("alpha beta gamma delta")),
            episodes = listOf(episode("alpha beta gamma extra")),
            scripts = emptyList(),
        )

        val result = routed.single()
        assertEquals("ep", result.destinationType)
        assertEquals(0.6, result.score)
        assertEquals("Rutina diaria", result.seriesName)
        assertEquals(2, result.episodeN)
        assertEquals(null, result.note)
    }

    @Test
    fun `taken episode adds the reinforcement note`() {
        val routed = router.route(
            ideas = listOf(idea("alpha beta gamma delta")),
            episodes = listOf(episode("alpha beta gamma extra", taken = true, n = 3)),
            scripts = emptyList(),
        )
        assertTrue(routed.single().note!!.contains("EP3 already has a script"), routed.single().note!!)
    }

    @Test
    fun `episode wins ties over script reinforcement`() {
        // Both score 0.6; episode threshold wins on equality.
        val routed = router.route(
            ideas = listOf(idea("alpha beta gamma delta")),
            episodes = listOf(episode("alpha beta gamma extra")),
            scripts = listOf(script("alpha beta gamma unico")),
        )
        assertEquals("ep", routed.single().destinationType)
    }

    @Test
    fun `script reinforcement requires the higher threshold`() {
        // Script tokens after stopwords: {alpha, beta, extra}; Jaccard
        // vs the idea = 2/5 = 0.4 >= 0.30 ref threshold.
        val routed = router.route(
            ideas = listOf(idea("alpha beta gamma delta")),
            episodes = emptyList(),
            scripts = listOf(script("alpha beta extra otro mas")),
        )
        assertEquals("reinforcement", routed.single().destinationType)
        assertEquals(0.4, routed.single().score)
        assertEquals("guion-acc-a", routed.single().slug)
    }

    @Test
    fun `below thresholds the idea pools with zero score`() {
        val routed = router.route(
            ideas = listOf(idea("completamente distinto tema zeta")),
            episodes = listOf(episode("alpha beta gamma")),
            scripts = listOf(script("alpha beta gamma")),
        )
        val result = routed.single()
        assertEquals("pool", result.destinationType)
        assertEquals(0.0, result.score)
        assertEquals("example.com", result.host)
    }

    @Test
    fun `custom thresholds move the decision boundary`() {
        val routed = router.route(
            ideas = listOf(idea("alpha beta gamma delta")),
            episodes = listOf(episode("alpha beta gamma extra")),
            scripts = emptyList(),
            epThreshold = 0.9,
        )
        assertEquals("pool", routed.single().destinationType)
    }

    @Test
    fun `payload run routes snapshot ideas and flags broken series`() {
        val fabrica = root.resolve("fabrica-guiones")
        val radar = fabrica.resolve("radar")
        Files.createDirectories(radar)
        Files.writeString(
            radar.resolve("2026-11-20_resultados.json"),
            """{"ideas": [{"titulo": "alpha beta gamma delta", "snippet": "", "host": "h1"}]}""",
        )
        val seriesDir = fabrica.resolve("series")
        Files.createDirectories(seriesDir)
        Files.writeString(
            seriesDir.resolve("acc-a.yml"),
            """
            id: rutina
            nombre: Rutina diaria
            cuenta: acc-a
            episodios:
              - n: 2
                tema: alpha beta gamma extra
                angulo: ""
            """.trimIndent(),
        )
        Files.writeString(seriesDir.resolve("rota.yml"), "cuenta: [roto")

        val report = router.routePayload(root, scriptInputs = emptyList())

        assertEquals("2026-11-20_resultados.json", report.snapshot)
        assertEquals(1, report.epCount)
        assertEquals(0, report.poolCount)
        val e3 = report.findings.single { it.rule == "E3-serie-rota" }
        assertEquals("FAIL", e3.severity)
        assertTrue(e3.detail.contains("rota.yml"), e3.detail)
    }

    @Test
    fun `payload without radar fails E1 and broken snapshot fails E2`() {
        val missing = router.routePayload(root, emptyList())
        assertEquals(listOf("E1-sin-radar"), missing.findings.map { it.rule })
        assertEquals(null, missing.snapshot)

        val radar = root.resolve("fabrica-guiones/radar")
        Files.createDirectories(radar)
        Files.writeString(radar.resolve("2026-11-20_resultados.json"), "{roto")
        val broken = router.routePayload(root, emptyList())
        assertTrue(broken.findings.any { it.rule == "E2-radar-roto" && it.severity == "FAIL" })
        assertEquals(0, broken.ideas.size)
    }

    @Test
    fun `mostly pool ideas warn E4 over the payload`() {
        val radar = root.resolve("fabrica-guiones/radar")
        Files.createDirectories(radar)
        val ideasJson = (1..10).joinToString(",") { index ->
            """{"titulo": "tema$index completamente distinto zeta", "snippet": "", "host": "h$index"}"""
        }
        Files.writeString(
            radar.resolve("2026-11-20_resultados.json"),
            """{"ideas": [$ideasJson]}""",
        )

        val report = router.routePayload(root, scriptInputs = emptyList())

        assertEquals(10, report.poolCount)
        val e4 = report.findings.single { it.rule == "E4-pool-grande" }
        assertEquals("AVISO", e4.severity)
        assertTrue(e4.detail.contains("10/10"), e4.detail)
    }
}
