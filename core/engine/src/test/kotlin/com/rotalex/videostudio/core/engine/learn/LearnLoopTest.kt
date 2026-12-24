package com.rotalex.videostudio.core.engine.learn

import com.rotalex.videostudio.core.domain.RadarMetricRow
import com.rotalex.videostudio.core.domain.RecipeBeat
import com.rotalex.videostudio.core.domain.VideoRecipe
import com.rotalex.videostudio.core.engine.radar.MetricsRadar
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LearnLoopTest {
    private fun recipe(
        slug: String = "demo",
        account: String = "cuenta1",
        hookText: String? = "Gancho",
        voiceId: String? = "voz-1",
        durationS: Double? = 30.0,
    ): VideoRecipe =
        VideoRecipe(
            slug = slug,
            account = account,
            style = "concept-drop",
            topic = "Atención",
            hookText = hookText,
            durationS = durationS,
            beats =
                listOf(
                    RecipeBeat(
                        id = "definicion",
                        role = "definicion",
                        tIn = 0.0,
                        tOut = 3.0,
                        onScreen = "narrative/definition-card",
                    ),
                ),
            voiceId = voiceId,
            musicTrack = null,
            engineVersion = "dev",
            createdAt = 1L,
        )

    private fun row(
        slug: String,
        views: Int,
        shares: Int = 0,
        retentionPct: Double = 40.0,
    ): RadarMetricRow =
        RadarMetricRow(
            date = "2026-01-01",
            slug = slug,
            platform = "tiktok",
            views = views,
            likes = 10,
            comments = 2,
            shares = shares,
            retentionPct = retentionPct,
            source = "manual",
        )

    private fun RadarMetricRow.withOptional(
        saves: Int?,
        followers: Int?,
    ): RadarMetricRow = copy(guardados = saves, seguidores = followers)

    /** Three rows totalling exactly 1000 views, the default minViews boundary. */
    private fun boundaryRows(
        slug: String = "demo",
        retentionPct: Double = 40.0,
        sharesTotal: Int = 3,
        savesTotal: Int? = 3,
        followersTotal: Int? = 1,
    ): List<RadarMetricRow> =
        listOf(
            row(slug, 400, sharesTotal, retentionPct).withOptional(savesTotal, followersTotal),
            row(slug, 300, 0, retentionPct).withOptional(savesTotal?.let { 0 }, followersTotal?.let { 0 }),
            row(slug, 300, 0, retentionPct).withOptional(savesTotal?.let { 0 }, followersTotal?.let { 0 }),
        )

    private fun verdictOf(
        recipes: List<VideoRecipe>,
        rows: List<RadarMetricRow>,
        rules: DecisionRules = DecisionRules.DEFAULT,
    ): String =
        LearnLoop
            .evaluate(recipes, rows, rules)
            .recipes
            .single()
            .verdict

    @Test
    fun `signals weight retention by views and rate the optional columns per 1k views`() {
        val rows =
            listOf(
                row("demo", 800, shares = 4, retentionPct = 50.0).withOptional(8, 2),
                row("demo", 200, shares = 1, retentionPct = 20.0).withOptional(2, 1),
            )
        val entry = LearnLoop.evaluate(listOf(recipe()), rows, DecisionRules.DEFAULT).recipes.single()

        assertEquals(44.0, entry.signals.retentionPct)
        assertEquals(5.0, entry.signals.sendsPer1kViews)
        assertEquals(10.0, entry.signals.savesPer1kViews)
        assertEquals(3.0, entry.signals.followersPer1kViews)
    }

    @Test
    fun `missing optional columns and zero views keep signals null never zero`() {
        val noColumns =
            LearnLoop
                .evaluate(
                    listOf(recipe()),
                    boundaryRows(savesTotal = null, followersTotal = null),
                    DecisionRules.DEFAULT,
                ).recipes
                .single()
        assertNull(noColumns.signals.savesPer1kViews)
        assertNull(noColumns.signals.followersPer1kViews)
        assertEquals(3.0, noColumns.signals.sendsPer1kViews)

        val partial =
            listOf(
                row("demo", 600).withOptional(3, null),
                row("demo", 400),
            )
        val partialEntry =
            LearnLoop.evaluate(listOf(recipe()), partial, DecisionRules.DEFAULT).recipes.single()
        assertNull(partialEntry.signals.savesPer1kViews)

        val zeroViews =
            LearnLoop
                .evaluate(
                    listOf(recipe()),
                    listOf(row("demo", 0, retentionPct = 90.0)),
                    DecisionRules.DEFAULT,
                ).recipes
                .single()
        assertNull(zeroViews.signals.retentionPct)
        assertNull(zeroViews.signals.sendsPer1kViews)
        assertEquals("insufficient-data", zeroViews.verdict)
    }

    @Test
    fun `verdict boundaries promote kill keep and insufficient at the exact cutoffs`() {
        val promote = verdictOf(listOf(recipe()), boundaryRows(retentionPct = 50.0))
        assertEquals("promote", promote)

        val kill = verdictOf(listOf(recipe()), boundaryRows(sharesTotal = 1))
        assertEquals("kill", kill)

        val mixed =
            verdictOf(
                listOf(recipe()),
                boundaryRows(retentionPct = 50.0, sharesTotal = 1),
            )
        assertEquals("keep", mixed)

        val neutral = verdictOf(listOf(recipe()), boundaryRows())
        assertEquals("keep", neutral)

        val exactFollowersKill =
            verdictOf(listOf(recipe()), boundaryRows(followersTotal = 0))
        assertEquals("kill", exactFollowersKill)
    }

    @Test
    fun `below minViews or minSamples is insufficient-data even with promote signals`() {
        val fewViews =
            listOf(
                row("demo", 333, shares = 9, retentionPct = 90.0).withOptional(9, 9),
                row("demo", 333, shares = 9, retentionPct = 90.0).withOptional(9, 9),
                row("demo", 333, shares = 9, retentionPct = 90.0).withOptional(9, 9),
            )
        assertEquals("insufficient-data", verdictOf(listOf(recipe()), fewViews))

        val fewRows =
            listOf(
                row("demo", 1000, shares = 9, retentionPct = 90.0).withOptional(9, 9),
                row("demo", 1000, shares = 9, retentionPct = 90.0).withOptional(9, 9),
            )
        assertEquals("insufficient-data", verdictOf(listOf(recipe()), fewRows))
    }

    @Test
    fun `promote verdict proposes the hook and the report always carries applied false`() {
        val report =
            LearnLoop.evaluate(
                listOf(recipe(), recipe(slug = "sin-gancho", hookText = null)),
                boundaryRows(retentionPct = 50.0) + boundaryRows(slug = "sin-gancho", retentionPct = 50.0),
                DecisionRules.DEFAULT,
            )

        assertEquals(false, report.applied)
        val encoded = Json { encodeDefaults = true }.encodeToString(report)
        assertTrue(encoded.contains("\"applied\":false"), encoded)
        assertEquals(1, report.proposals.size)
        assertEquals("Gancho", report.proposals.single().hookText)
        assertEquals("demo", report.proposals.single().slug)
    }

    @Test
    fun `rows join only unambiguous slugs and the rest stay unattributed`() {
        val recipes =
            listOf(
                recipe(slug = "demo", account = "cuenta1"),
                recipe(slug = "demo", account = "cuenta2"),
                recipe(slug = "solo", account = "cuenta1"),
            )
        val rows = boundaryRows(slug = "demo") + boundaryRows(slug = "solo") + boundaryRows(slug = "huerfano")
        val report = LearnLoop.evaluate(recipes, rows, DecisionRules.DEFAULT)

        assertEquals(listOf("demo", "huerfano"), report.unattributed.map { it.slug })
        assertEquals(1000, report.unattributed.first().views)
        assertEquals(0, report.recipes.single { it.account == "cuenta1" && it.slug == "demo" }.rows)
        assertEquals(3, report.recipes.single { it.slug == "solo" }.rows)
        assertEquals(
            listOf("cuenta1/demo", "cuenta1/solo", "cuenta2/demo"),
            report.recipes.map { "${it.account}/${it.slug}" },
        )
    }

    @Test
    fun `one differing dimension is attributable and carries signal deltas`() {
        val first = recipe(slug = "aaa", hookText = "Gancho A")
        val second = recipe(slug = "bbb", hookText = "Gancho B")
        val rows =
            boundaryRows(slug = "aaa", retentionPct = 50.0) +
                boundaryRows(slug = "bbb", retentionPct = 40.0)
        val report = LearnLoop.evaluate(listOf(first, second), rows, DecisionRules.DEFAULT)

        assertEquals(1, report.comparisons.size)
        val comparison = report.comparisons.single()
        assertEquals("attributable", comparison.verdict)
        assertEquals("hookText", comparison.dimension)
        assertEquals(listOf("hookText"), comparison.differingDimensions)
        assertEquals(10.0, comparison.deltas["retentionPct"])
    }

    @Test
    fun `several differing dimensions or a null dimension stay confounded`() {
        val voiceAndHook =
            LearnLoop
                .evaluate(
                    listOf(
                        recipe(slug = "aaa", hookText = "A", voiceId = "voz-1"),
                        recipe(slug = "bbb", hookText = "B", voiceId = "voz-2"),
                    ),
                    boundaryRows(slug = "aaa") + boundaryRows(slug = "bbb"),
                    DecisionRules.DEFAULT,
                ).comparisons
                .single()
        assertEquals("confounded", voiceAndHook.verdict)
        assertEquals(listOf("hookText", "voiceId"), voiceAndHook.differingDimensions)

        val nullDuration =
            LearnLoop
                .evaluate(
                    listOf(
                        recipe(slug = "aaa", durationS = 30.0),
                        recipe(slug = "bbb", durationS = null),
                    ),
                    boundaryRows(slug = "aaa") + boundaryRows(slug = "bbb"),
                    DecisionRules.DEFAULT,
                ).comparisons
                .single()
        assertEquals("confounded", nullDuration.verdict)
        assertEquals(listOf("durationBucket"), nullDuration.differingDimensions)

        val identical =
            LearnLoop.evaluate(
                listOf(recipe(slug = "aaa"), recipe(slug = "bbb")),
                boundaryRows(slug = "aaa") + boundaryRows(slug = "bbb"),
                DecisionRules.DEFAULT,
            )
        assertTrue(identical.comparisons.isEmpty(), "identical dimensions emit no comparison")
    }

    @Test
    fun `legacy csv parses with null optional signals and extended csv parses values`() {
        val legacy =
            """
            fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente
            2026-01-01,demo,tiktok,400,10,2,1,50,manual
            """.trimIndent()
        val legacyRows = MetricsRadar().parseRows(legacy)
        assertEquals(1, legacyRows.size)
        assertNull(legacyRows.single().guardados)
        assertNull(legacyRows.single().seguidores)

        val extended =
            """
            fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente,guardados,seguidores
            2026-01-01,demo,tiktok,400,10,2,1,50,manual,7,2
            2026-01-02,demo,tiktok,300,5,1,0,40,manual,,
            2026-01-03,demo,tiktok,300,5,1,0,40,manual,malo,1
            """.trimIndent()
        val extendedRows = MetricsRadar().parseRows(extended)
        assertEquals(2, extendedRows.size)
        assertEquals(7, extendedRows[0].guardados)
        assertEquals(2, extendedRows[0].seguidores)
        assertEquals(0, extendedRows[1].guardados)
        assertEquals(0, extendedRows[1].seguidores)
    }
}
