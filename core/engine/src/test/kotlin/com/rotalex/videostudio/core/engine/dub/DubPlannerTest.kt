package com.rotalex.videostudio.core.engine.dub

import com.rotalex.videostudio.core.domain.DubScore
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class DubPlannerTest {

    @TempDir
    lateinit var root: Path

    private val planner = DubPlanner()

    @Test
    fun `scores average retention and views per slug skipping junk rows`() {
        val csv = """
            # exporte
            fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente
            2026-11-23,uno-acc-a,tiktok,1000,0,0,0,80,yt
            2026-11-24,uno-acc-a,tiktok,3000,0,0,0,60,yt
            2026-11-24,dos-acc-a,tiktok,100,0,0,0,50,yt
            2026-11-25,corta,yt
            2026-11-25,roto-acc-a,tiktok,muchas,0,0,0,50,yt
        """.trimIndent()

        val scores = DubPlanner.scoresFromMetrics(csv)

        assertEquals(2, scores.size)
        val uno = scores.getValue("uno-acc-a")
        assertEquals(70.0, uno.retProm)
        assertEquals(2000.0, uno.viewsProm)
        assertEquals(231.1, uno.score) // 70 * log10(2001) = 231.08 -> 231.1
        assertEquals(2, uno.rows)
        assertEquals(1, scores.getValue("dos-acc-a").rows)
    }

    @Test
    fun `inclusive percentile interpolates like CPython quantiles`() {
        val pool = listOf(10.0, 20.0, 30.0, 40.0)
        assertEquals(25.0, DubPlanner.percentileInclusive(pool, 50))
        assertEquals(32.5, DubPlanner.percentileInclusive(pool, 75))
        assertEquals(40.0, DubPlanner.percentileInclusive(pool, 100))
        assertEquals(10.0, DubPlanner.percentileInclusive(pool, 0))
        assertEquals(7.0, DubPlanner.percentileInclusive(listOf(7.0), 50))
        assertEquals(0.0, DubPlanner.percentileInclusive(emptyList(), 50))
        // Odd pool: P50 is the middle value (position 2 of 5).
        assertEquals(30.0, DubPlanner.percentileInclusive(listOf(10.0, 20.0, 30.0, 40.0, 50.0), 50))
    }

    @Test
    fun `threshold parsing mirrors the legacy arg rules`() {
        val pool = listOf(10.0, 20.0, 30.0, 40.0)
        assertEquals(25.0, DubPlanner.thresholdFor("P50", pool))
        assertEquals(32.5, DubPlanner.thresholdFor("p75", pool))
        assertEquals(42.5, DubPlanner.thresholdFor("42.5", pool))
        assertEquals(42.0, DubPlanner.thresholdFor("42", pool))
        assertEquals(0.5, DubPlanner.thresholdFor(".5", pool))
        assertEquals(0.0, DubPlanner.thresholdFor("5.5.5", pool))
        assertEquals(0.0, DubPlanner.thresholdFor("alto", pool))
        assertEquals(0.0, DubPlanner.thresholdFor("P50", emptyList()))
    }

    @Test
    fun `language of canonicalizes dub suffixes`() {
        assertEquals("pt-BR", DubPlanner.languageOf("guion-x-dubptbr.yaml"))
        assertEquals("pt-BR", DubPlanner.languageOf("guion-x-dubpt.yaml"))
        assertEquals("en-US", DubPlanner.languageOf("guion-x-dubenus.yaml"))
        assertEquals("es-419", DubPlanner.languageOf("guion-x-dubes419.yaml"))
        assertEquals("fr", DubPlanner.languageOf("guion-x-dubfr.yaml"))
        assertEquals(null, DubPlanner.languageOf("guion-x.yaml"))
    }

    private fun score(slug: String, value: Double) = DubScore(
        retProm = value,
        viewsProm = 100.0,
        score = value,
        rows = 1,
    )

    @Test
    fun `plan states already-dubbed proposed below-threshold and no-data`() {
        val scores = mapOf(
            "alto-acc-a" to score("alto-acc-a", 90.0),
            "medio-acc-a" to score("medio-acc-a", 50.0),
            "bajo-acc-a" to score("bajo-acc-a", 10.0),
        )
        val dubbed = mapOf(
            "alto-acc-a" to setOf("pt-BR"),
            "fantasma-acc-a" to setOf("en-US"),
        )

        val report = planner.plan(scores, dubbed, thresholdArg = "40")

        val bySlug = report.plan.associateBy { it.slug }
        assertEquals("already-dubbed", bySlug.getValue("alto-acc-a").state)
        assertEquals(
            listOf("en-US", "es-419"),
            bySlug.getValue("alto-acc-a").proposedLanguages,
        )
        assertEquals("proposed", bySlug.getValue("medio-acc-a").state)
        assertEquals(
            listOf("pt-BR", "en-US", "es-419"),
            bySlug.getValue("medio-acc-a").proposedLanguages,
        )
        assertEquals("below-threshold", bySlug.getValue("bajo-acc-a").state)
        assertEquals(emptyList(), bySlug.getValue("bajo-acc-a").proposedLanguages)
        assertEquals("no-performance-data", bySlug.getValue("fantasma-acc-a").state)
        assertEquals(listOf("en-US"), bySlug.getValue("fantasma-acc-a").currentLanguages)
        assertEquals(40.0, report.threshold)
        assertTrue(report.findings.any { it.rule == "D1-plan-listo" && it.severity == "AVISO" })
    }

    @Test
    fun `empty metrics warn D0 and produce no proposals`() {
        val report = planner.plan(emptyMap(), emptyMap(), "P50")
        assertEquals(listOf("D0-sin-datos"), report.findings.map { it.rule })
        assertEquals(0.0, report.threshold)
        assertTrue(report.plan.isEmpty())
    }

    @Test
    fun `payload run reads metrics and dubbed files from disk`() {
        val fabrica = root.resolve("fabrica-guiones")
        val metricas = fabrica.resolve("metricas")
        Files.createDirectories(metricas)
        Files.writeString(
            metricas.resolve("metricas.csv"),
            """
            fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente
            2026-11-23,uno-acc-a,tiktok,1000,0,0,0,80,yt
            2026-11-23,dos-acc-a,tiktok,100,0,0,0,10,yt
            """.trimIndent(),
        )
        val dubs = fabrica.resolve("guiones-dub")
        Files.createDirectories(dubs)
        Files.writeString(dubs.resolve("guion-tema_acc-a-dubptbr.yaml"), "estilo: x\n")

        val report = planner.analyzePayload(root, "P50")

        // uno score = 80*log10(1001)=240.1 -> proposed all candidates.
        // tema-acc-a (from the dubbed file) has no metrics -> no-data state.
        val bySlug = report.plan.associateBy { it.slug }
        assertEquals("proposed", bySlug.getValue("uno-acc-a").state)
        assertEquals("no-performance-data", bySlug.getValue("tema-acc-a").state)
        assertEquals(listOf("pt-BR"), bySlug.getValue("tema-acc-a").currentLanguages)
    }
}
