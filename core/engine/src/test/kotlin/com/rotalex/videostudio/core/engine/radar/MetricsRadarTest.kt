package com.rotalex.videostudio.core.engine.radar

import com.rotalex.videostudio.core.domain.RadarMetricRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MetricsRadarTest {

    private val radar = MetricsRadar()

    @Test
    fun `parseRows skips comments header blanks and slugless rows`() {
        val csv = """
            # comentario inicial
            fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente
            2026-11-23,uno-acc-a,tiktok,1000,10,2,3,50.5,yt

            2026-11-24,,tiktok,100,0,0,0,10,yt
            2026-11-25,dos-acc-a,tiktok,,5,,2,,yt
        """.trimIndent()

        val rows = radar.parseRows(csv)

        assertEquals(2, rows.size)
        assertEquals(1000, rows[0].views)
        assertEquals(50.5, rows[0].retentionPct)
        assertEquals(0, rows[1].views)
        assertEquals(5, rows[1].likes)
        assertEquals(0.0, rows[1].retentionPct)
        assertEquals("dos-acc-a", rows[1].slug)
    }

    @Test
    fun `parseRows skips non-numeric rows instead of crashing`() {
        val csv = """
            fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente
            2026-11-23,roto-acc-a,tiktok,muchas,0,0,0,50,yt
            2026-11-23,ok-acc-a,tiktok,100,0,0,0,50,yt
        """.trimIndent()

        val rows = radar.parseRows(csv)
        assertEquals(listOf("ok-acc-a"), rows.map { it.slug })
    }

    @Test
    fun `score row matches the legacy weighted formula`() {
        val row = RadarMetricRow(
            slug = "x-acc-a",
            views = 1000,
            likes = 10,
            comments = 2,
            shares = 3,
            retentionPct = 50.0,
        )
        // 1000*0.5 + 4*3 + 2*2 + 10 = 526
        assertEquals(526.0, radar.scoreOf(row))
    }

    @Test
    fun `format and account derive from slug conventions`() {
        assertEquals("myth-tear", radar.formatOf("myth-tear-feroz"))
        assertEquals("stat-rush", radar.formatOf("stat-rush-xyz"))
        assertEquals("formato-raro", radar.formatOf("formato-raro-extra"))
        assertEquals("sinformato", radar.formatOf("sinformato"))

        assertEquals("mentalidad_feroz", radar.accountOf("myth-tear-feroz"))
        assertEquals("estoico_diario", radar.accountOf("story-turn-diario"))
        assertEquals("riqueza_mental", radar.accountOf("concept-drop-mental"))
        assertEquals("unknown", radar.accountOf("mystery-xyz"))
    }

    @Test
    fun `buildReport aggregates slugs combos and recommendations`() {
        val rows = listOf(
            RadarMetricRow(slug = "myth-tear-feroz", views = 12400, likes = 980, comments = 64, shares = 122, retentionPct = 61.0),
            RadarMetricRow(slug = "myth-tear-feroz", views = 5100, likes = 310, comments = 18, shares = 41, retentionPct = 47.0),
            RadarMetricRow(slug = "story-turn-diario", views = 8200, likes = 890, comments = 71, shares = 96, retentionPct = 72.0),
            RadarMetricRow(slug = "stat-rush-feroz", views = 2100, likes = 130, comments = 6, shares = 9, retentionPct = 33.0),
        )

        val report = radar.buildReport(rows)

        assertEquals(4, report.rows)
        assertEquals("myth-tear-feroz", report.slugs.first().slug)
        assertEquals(12067.0, report.slugs.first().score)
        assertEquals(54.0, report.slugs.first().avgRetentionPct)
        assertEquals(2, report.slugs.first().rows)
        assertEquals(17500, report.slugs.first().views)

        val combos = report.combos
        assertEquals("myth-tear", combos.first().format)
        assertEquals("mentalidad_feroz", combos.first().account)
        assertEquals(12067.0, combos.first().score)

        assertTrue(
            report.recommendations.any { it.contains("prioritize") && it.contains("myth-tear") },
            report.recommendations.toString(),
        )
        assertTrue(
            report.recommendations.any { it.contains("retention < 40%") && it.contains("stat-rush-feroz") },
            report.recommendations.toString(),
        )
        assertTrue(
            report.recommendations.any { it.startsWith("in mentalidad_feroz:") },
            report.recommendations.toString(),
        )
    }

    @Test
    fun `demo rows reproduce the legacy selftest order`() {
        val report = radar.buildReport(MetricsRadar.DEMO_ROWS)
        assertEquals("myth-tear-feroz", report.slugs.first().slug)
        assertEquals("myth-tear × mentalidad_feroz", "${report.combos.first().format} × ${report.combos.first().account}")
        assertEquals(MetricsRadar.DEMO_ROWS.size, report.rows)
    }

    @Test
    fun `empty rows produce an empty report without recommendations`() {
        val report = radar.buildReport(emptyList())
        assertEquals(0, report.rows)
        assertTrue(report.slugs.isEmpty())
        assertTrue(report.combos.isEmpty())
        assertTrue(report.recommendations.isEmpty())
    }

    @Test
    fun `single combo per account omits the prune suggestion`() {
        val rows = listOf(
            RadarMetricRow(slug = "story-turn-diario", views = 1000, retentionPct = 80.0),
        )
        val report = radar.buildReport(rows)
        assertEquals(2, report.recommendations.size, report.recommendations.toString())
        assertTrue(report.recommendations[1].startsWith("in estoico_diario:"))
        assertTrue(!report.recommendations[1].contains("prune"), report.recommendations[1])
    }
}
