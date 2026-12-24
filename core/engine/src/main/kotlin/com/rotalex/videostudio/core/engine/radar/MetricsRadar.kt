package com.rotalex.videostudio.core.engine.radar

import com.rotalex.videostudio.core.domain.RadarCombo
import com.rotalex.videostudio.core.domain.RadarMetricRow
import com.rotalex.videostudio.core.domain.RadarReport
import com.rotalex.videostudio.core.domain.RadarSlugScore
import com.rotalex.videostudio.core.engine.script.GuionStyles
import kotlin.math.round

/**
 * Metrics radar (legacy T9): closes the learning loop from the
 * platform metrics CSV — per-slug performance scores, format×account
 * aggregates and a recommendation for the next batch. Nothing is
 * invented: without rows there is no score and no recommendation.
 */
class MetricsRadar {

    /**
     * Parses the metrics CSV by header names, skipping comment
     * lines, slug-less rows and rows whose numeric cells do not
     * parse (the legacy crashes on those; skipping is the documented
     * hardening deviation). Empty numeric cells count as zero.
     */
    fun parseRows(csvText: String): List<RadarMetricRow> {
        val lines = csvText.lineSequence()
            .filter { !it.trimStart().startsWith("#") }
            .toList()
        if (lines.isEmpty()) return emptyList()
        val header = lines.first().split(",").map { it.trim() }
        fun column(row: List<String>, name: String): String {
            val index = header.indexOf(name)
            return if (index >= 0 && index < row.size) row[index].trim() else ""
        }
        val rows = mutableListOf<RadarMetricRow>()
        for (line in lines.drop(1)) {
            if (line.isBlank()) continue
            val cells = line.split(",")
            val slug = column(cells, "slug")
            if (slug.isEmpty()) continue
            val views = parseIntOrNullSkipping(column(cells, "views")) ?: continue
            val likes = parseIntOrNullSkipping(column(cells, "likes")) ?: continue
            val comments = parseIntOrNullSkipping(column(cells, "comentarios")) ?: continue
            val shares = parseIntOrNullSkipping(column(cells, "compartidos")) ?: continue
            val retention = parseDoubleOrNullSkipping(column(cells, "retencion_pct")) ?: continue
            val saves =
                if ("guardados" in header) {
                    parseIntOrNullSkipping(column(cells, "guardados")) ?: continue
                } else {
                    null
                }
            val followers =
                if ("seguidores" in header) {
                    parseIntOrNullSkipping(column(cells, "seguidores")) ?: continue
                } else {
                    null
                }
            rows += RadarMetricRow(
                date = column(cells, "fecha"),
                slug = slug,
                platform = column(cells, "plataforma"),
                views = views,
                likes = likes,
                comments = comments,
                shares = shares,
                retentionPct = retention,
                source = column(cells, "fuente"),
                guardados = saves,
                seguidores = followers,
            )
        }
        return rows
    }

    private fun parseIntOrNullSkipping(raw: String): Int? =
        if (raw.isEmpty()) 0 else raw.toIntOrNull()

    private fun parseDoubleOrNullSkipping(raw: String): Double? =
        if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull()

    /** The per-row watch-time proxy score. */
    fun scoreOf(row: RadarMetricRow): Double =
        row.views * row.retentionPct / 100.0 +
            4.0 * row.shares + 2.0 * row.comments + row.likes

    /** The format of a slug: a known style prefix, else the slug minus its last segment. */
    fun formatOf(slug: String): String {
        for (style in GuionStyles.all) {
            if (slug.startsWith(style.id)) return style.id
        }
        return slug.substringBeforeLast("-", slug)
    }

    /** The account of a slug by its legacy suffixes; `unknown` when none match. */
    fun accountOf(slug: String): String {
        for ((suffix, account) in ACCOUNT_SUFFIXES) {
            if (slug.endsWith("-$suffix")) return account
        }
        return "unknown"
    }

    fun buildReport(rows: List<RadarMetricRow>): RadarReport {
        val bySlug = LinkedHashMap<String, SlugAccumulator>()
        for (row in rows) {
            val acc = bySlug.getOrPut(row.slug) { SlugAccumulator() }
            acc.score += scoreOf(row)
            acc.views += row.views
            acc.rows++
            acc.retentions += row.retentionPct
        }
        val slugs = bySlug.entries.map { (slug, acc) ->
            RadarSlugScore(
                slug = slug,
                format = formatOf(slug),
                account = accountOf(slug),
                score = oneDecimal(acc.score),
                views = acc.views,
                rows = acc.rows,
                avgRetentionPct = if (acc.retentions.isEmpty()) {
                    0.0
                } else {
                    oneDecimal(acc.retentions.average())
                },
            )
        }.sortedByDescending { it.score }

        val combosByKey = LinkedHashMap<Pair<String, String>, ComboAccumulator>()
        for (score in slugs) {
            val acc = combosByKey.getOrPut(score.format to score.account) { ComboAccumulator() }
            acc.score += score.score
            acc.slugs += score.slug
        }
        val combos = combosByKey.entries.map { (key, acc) ->
            RadarCombo(
                format = key.first,
                account = key.second,
                score = oneDecimal(acc.score),
                slugs = acc.slugs.sorted(),
            )
        }.sortedByDescending { it.score }

        return RadarReport(
            rows = rows.size,
            slugs = slugs,
            combos = combos,
            recommendations = recommendations(slugs, combos),
            note = SCORE_NOTE,
        )
    }

    private fun recommendations(
        slugs: List<RadarSlugScore>,
        combos: List<RadarCombo>,
    ): List<String> {
        if (combos.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        val top = combos.first()
        out += "prioritize the format/account \"${top.format} × ${top.account}\" in the next batch " +
            "(score ${top.score.toInt()}, ${top.slugs.size} video(s))"
        val byAccount = combos.groupBy { it.account }
        for ((account, accountCombos) in byAccount) {
            val sorted = accountCombos.sortedByDescending { it.score }
            val prune = if (sorted.size > 1) {
                " · prune/try ${sorted.last().format}"
            } else {
                ""
            }
            out += "in $account: 1st choice ${sorted.first().format}$prune"
        }
        val weak = slugs.filter { it.avgRetentionPct < 40 && it.views >= 1000 }
        if (weak.isNotEmpty()) {
            out += "retention < 40% with significant views: review hook/pacing of " +
                weak.joinToString(", ") { it.slug }
        }
        return out
    }

    private class SlugAccumulator {
        var score = 0.0
        var views = 0
        var rows = 0
        val retentions = mutableListOf<Double>()
    }

    private class ComboAccumulator {
        var score = 0.0
        val slugs = mutableListOf<String>()
    }

    companion object {
        const val SCORE_NOTE =
            "score = views × retencion/100 + 4×compartidos + 2×comentarios + likes"

        val ACCOUNT_SUFFIXES = mapOf(
            "feroz" to "mentalidad_feroz",
            "diario" to "estoico_diario",
            "mental" to "riqueza_mental",
        )

        val TEMPLATE_HEADER = listOf(
            "fecha", "slug", "plataforma", "views", "likes", "comentarios",
            "compartidos", "retencion_pct", "fuente",
        )

        val TEMPLATE_NOTE = listOf(
            "# One row per published video. slug = salidas/ folder (e.g. myth-tear-feroz).",
            "# retencion_pct = average % of video watched (platform AVR/retention).",
            "# fuente = where the number came from (e.g. tiktok-analytics, yt-studio).",
        )

        val DEMO_ROWS: List<RadarMetricRow> = listOf(
            RadarMetricRow("2026-11-18", "myth-tear-feroz", "tiktok", 12400, 980, 64, 122, 61.0, "demo"),
            RadarMetricRow("2026-11-18", "myth-tear-feroz", "youtube_shorts", 5100, 310, 18, 41, 47.0, "demo"),
            RadarMetricRow("2026-11-18", "story-turn-diario", "tiktok", 8200, 890, 71, 96, 72.0, "demo"),
            RadarMetricRow("2026-11-18", "stat-rush-feroz", "tiktok", 2100, 130, 6, 9, 33.0, "demo"),
            RadarMetricRow("2026-11-18", "concept-drop-mental", "tiktok", 6900, 720, 39, 88, 68.0, "demo"),
            RadarMetricRow("2026-11-18", "method-steps-diario", "youtube_shorts", 1900, 95, 4, 12, 38.0, "demo"),
        )

        private fun oneDecimal(value: Double): Double = round(value * 10) / 10
    }
}
