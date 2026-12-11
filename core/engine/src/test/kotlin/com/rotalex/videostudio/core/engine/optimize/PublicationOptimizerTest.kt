package com.rotalex.videostudio.core.engine.optimize

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class PublicationOptimizerTest {

    @TempDir
    lateinit var root: Path

    private val optimizer = PublicationOptimizer()

    private fun row(
        slug: String,
        platform: String = "tiktok",
        views: Int = 100,
        retention: Double = 50.0,
        hour: String = "",
    ) = MetricRow(slug = slug, platform = platform, views = views, retentionPct = retention, hour = hour)

    private fun enoughRows(): List<MetricRow> = listOf(
        row("best-acc-a", views = 300, retention = 80.0, hour = "18:30"),
        row("mid-acc-a", views = 200, retention = 60.0, hour = "18:05"),
        row("worst-acc-a", views = 100, retention = 40.0, hour = "09:15"),
        row("best-acc-a", views = 310, retention = 82.0, hour = "18:45"),
        row("mid-acc-a", views = 210, retention = 62.0, hour = "18:20"),
        row("worst-acc-a", views = 110, retention = 42.0, hour = "09:40"),
        row("best-acc-a", views = 320, retention = 84.0, hour = "18:10"),
        row("mid-acc-a", views = 220, retention = 64.0, hour = "09:05"),
        row("worst-acc-a", views = 120, retention = 44.0, hour = "09:50"),
        row("best-acc-a", views = 330, retention = 86.0, hour = "18:55"),
    )

    @Test
    fun `enough rows produce hashtag and hour suggestions per group`() {
        val report = optimizer.analyze(
            rows = enoughRows(),
            accountBySlug = mapOf(
                "best-acc-a" to "acc-a",
                "mid-acc-a" to "acc-a",
                "worst-acc-a" to "acc-a",
            ),
            hashtagsOf = { slug ->
                when (slug) {
                    "best-acc-a" -> listOf("#ganador")
                    "worst-acc-a" -> listOf("#perdedor")
                    else -> listOf("#mid")
                }
            },
        )

        assertEquals(1, report.summary.groups)
        assertEquals(10, report.summary.rows)
        assertEquals(2, report.summary.suggestions)
        val group = report.groups.single()
        assertEquals("acc-a", group.account)
        assertEquals("tiktok", group.platform)
        assertEquals(10, group.rows)
        assertEquals(222.0, group.avgViews)
        assertEquals(64.4, group.avgRetention)
        assertEquals("best-acc-a", group.bestSlug)
        assertEquals(86.0, group.bestRetention)
        assertEquals("worst-acc-a", group.worstSlug)
        assertEquals(40.0, group.worstRetention)
        assertEquals(listOf("#ganador"), group.suggestedHashtags)
        // 18:00 bucket: 80,60,82,62,84,86 -> avg 75.67; 09:00: 40,42,44,64 -> 47.5
        assertEquals("18:00", group.suggestedHour)
        assertTrue(report.findings.isEmpty(), report.findings.toString())
    }

    @Test
    fun `few rows aggregate without suggestions and warn O2`() {
        val report = optimizer.analyze(
            rows = listOf(
                row("a-acc-a", retention = 70.0, hour = "18:00"),
                row("b-acc-a", retention = 50.0, hour = "18:30"),
                row("c-acc-a", retention = 60.0, hour = "18:45"),
            ),
            accountBySlug = mapOf("a-acc-a" to "acc-a", "b-acc-a" to "acc-a", "c-acc-a" to "acc-a"),
            hashtagsOf = { listOf("#x") },
        )

        assertEquals(0, report.summary.suggestions)
        assertEquals(null, report.groups.single().suggestedHashtags)
        assertEquals(null, report.groups.single().suggestedHour)
        assertEquals(listOf("O2-pocos-datos"), report.findings.map { it.rule })
        assertEquals("AVISO", report.findings.single().severity)
    }

    @Test
    fun `hour buckets below the per-group minimum do not suggest`() {
        val rows = enoughRows().map { it.copy(hour = "") } + listOf(
            row("best-acc-a", retention = 90.0, hour = "18:00"),
            row("mid-acc-a", retention = 91.0, hour = "18:30"),
        )
        val report = optimizer.analyze(
            rows = rows,
            accountBySlug = mapOf(
                "best-acc-a" to "acc-a",
                "mid-acc-a" to "acc-a",
                "worst-acc-a" to "acc-a",
            ),
        )
        assertEquals(null, report.groups.single().suggestedHour)
    }

    @Test
    fun `identical hashtag sets do not suggest`() {
        val report = optimizer.analyze(
            rows = enoughRows(),
            accountBySlug = mapOf(
                "best-acc-a" to "acc-a",
                "mid-acc-a" to "acc-a",
                "worst-acc-a" to "acc-a",
            ),
            hashtagsOf = { listOf("#mismo") },
        )
        assertEquals(null, report.groups.single().suggestedHashtags)
        assertEquals(1, report.summary.suggestions) // hour only
    }

    @Test
    fun `unknown slug account falls into the unknown bucket`() {
        val report = optimizer.analyze(
            rows = listOf(row("fantasma", retention = 10.0)),
            accountBySlug = emptyMap(),
        )
        assertEquals("(unknown-account)", report.groups.single().account)
    }

    @Test
    fun `empty rows report O5 without data`() {
        val report = optimizer.analyze(emptyList(), emptyMap())
        assertEquals(listOf("O5-sin-datos"), report.findings.map { it.rule })
        assertEquals(0, report.summary.groups)
    }

    @Test
    fun `csv parsing honors comments header hora column and malformed rows`() {
        val csv = """
            # exporte de la plataforma
            fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente
            2026-11-23,best-acc-a,tiktok,300.9,10,2,1,80.5,yt,18:30
            2026-11-24,mid-acc-a,tiktok,200,5,1,0,60,yt
            2026-11-25,roto-acc-a,tiktok,muchas,5,1,0,50,yt

            2026-11-26,extra-acc-a,tiktok,100,5,1,0,50,yt,18:00,sobra
        """.trimIndent()

        val (rows, errors) = PublicationOptimizer.parseMetrics(csv)

        assertEquals(2, rows.size)
        assertEquals(300, rows[0].views)
        assertEquals(80.5, rows[0].retentionPct)
        assertEquals("18:30", rows[0].hour)
        assertEquals("", rows[1].hour)
        assertEquals(2, errors.size)
        assertTrue(errors.all { it.rule == "O1-fila-malformada" && it.severity == "FAIL" })
        assertTrue(errors[0].detail.contains("line 4"), errors[0].detail)
        assertTrue(errors[0].detail.contains("not numeric"), errors[0].detail)
        assertTrue(errors[1].detail.contains("line 6"), errors[1].detail)
        assertTrue(errors[1].detail.contains("extra columns"), errors[1].detail)
    }

    @Test
    fun `analyzePayload reads metrics and publish kits from disk`() {
        val fabrica = root.resolve("fabrica-guiones")
        val metricas = fabrica.resolve("metricas")
        Files.createDirectories(metricas)
        val rowsText = enoughRows().joinToString("\n") { row ->
            val hourPart = if (row.hour.isEmpty()) "" else ",${row.hour}"
            "2026-11-23,${row.slug},${row.platform},${row.views},0,0,0,${row.retentionPct},yt$hourPart"
        }
        Files.writeString(
            metricas.resolve("metricas.csv"),
            "fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente\n$rowsText\n",
        )
        fun kit(slug: String, tags: String) {
            val dir = fabrica.resolve("salidas/$slug/publish")
            Files.createDirectories(dir)
            Files.writeString(
                dir.resolve("publish-kit.json"),
                """{"slug": "$slug", "cuenta": "acc-a", "hashtags": $tags}""",
            )
        }
        kit("best-acc-a", """["#ganador"]""")
        kit("worst-acc-a", """["#perdedor"]""")
        kit("mid-acc-a", """["#mid"]""")

        val report = optimizer.analyzePayload(root)

        assertEquals(1, report.summary.groups)
        assertEquals(listOf("#ganador"), report.groups.single().suggestedHashtags)
        assertEquals("18:00", report.groups.single().suggestedHour)
    }

    @Test
    fun `missing csv reports O0 failure`() {
        val report = optimizer.analyzePayload(root.resolve("nada"))
        assertEquals(listOf("O0-sin-csv"), report.findings.map { it.rule })
        assertEquals("FAIL", report.findings.single().severity)
        assertEquals(1, report.summary.fails)
    }
}
