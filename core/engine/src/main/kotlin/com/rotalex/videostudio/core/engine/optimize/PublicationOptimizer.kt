package com.rotalex.videostudio.core.engine.optimize

import com.rotalex.videostudio.core.domain.OptimizationFinding
import com.rotalex.videostudio.core.domain.OptimizationGroup
import com.rotalex.videostudio.core.domain.OptimizationReport
import com.rotalex.videostudio.core.domain.OptimizationSummary
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.round
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * One parsed metrics row.
 */
data class MetricRow(
    val slug: String,
    val platform: String,
    val views: Int,
    val retentionPct: Double,
    val hour: String = "",
)

/**
 * Publication optimizer (legacy T35): crosses `metricas.csv`
 * performance with what each row declares (publish-kit hashtags,
 * publication hour) and suggests, per account×platform, the best
 * slug's hashtag set and the best average-retention hour bucket.
 * With few rows it only reports aggregates — it never correlates
 * without data. Suggestions are advice; only malformed CSV rows
 * (and a missing CSV) fail.
 */
class PublicationOptimizer {

    fun analyzePayload(payloadRoot: Path): OptimizationReport {
        val fabrica = payloadRoot.resolve("fabrica-guiones")
        val metricsFile = fabrica.resolve("metricas").resolve("metricas.csv")
        if (!Files.isRegularFile(metricsFile)) {
            return missingCsvReport()
        }
        val (rows, errors) = parseMetrics(Files.readString(metricsFile))
        val salidas = fabrica.resolve("salidas")
        val accountBySlug = accountBySlug(salidas)
        return analyze(rows, accountBySlug, errors) { slug ->
            hashtagsOf(salidas, slug)
        }
    }

    fun missingCsvReport(): OptimizationReport = OptimizationReport(
        summary = OptimizationSummary(rows = 0, groups = 0, suggestions = 0, fails = 1, warnings = 0),
        groups = emptyList(),
        findings = listOf(
            OptimizationFinding(
                severity = "FAIL",
                rule = "O0-sin-csv",
                detail = "metricas/metricas.csv does not exist — it is the radar metrics table (T9); " +
                    "create it with the T9 header",
            ),
        ),
    )

    fun analyze(
        rows: List<MetricRow>,
        accountBySlug: Map<String, String>,
        parseFindings: List<OptimizationFinding> = emptyList(),
        hashtagsOf: (slug: String) -> List<String>? = { null },
    ): OptimizationReport {
        val findings = parseFindings.toMutableList()
        val sufficient = rows.size >= MIN_ROWS
        if (rows.isNotEmpty() && !sufficient) {
            findings += OptimizationFinding(
                severity = "AVISO",
                rule = "O2-pocos-datos",
                detail = "${rows.size} rows in metricas.csv (< $MIN_ROWS) — " +
                    "reporting aggregates, not suggesting changes yet",
            )
        }

        val groupsByKey = rows.groupBy { row ->
            (accountBySlug[row.slug]?.takeIf { it.isNotBlank() } ?: UNKNOWN_ACCOUNT) to row.platform
        }

        var suggestionEvents = 0
        val groups = groupsByKey.entries.sortedWith(
            compareBy<Map.Entry<Pair<String, String>, List<MetricRow>>> { it.key.first }
                .thenBy { it.key.second },
        ).map { (key, groupRows) ->
            val best = groupRows.maxByOrNull { it.retentionPct }!!
            val worst = groupRows.minByOrNull { it.retentionPct }!!

            var suggestedHashtags: List<String>? = null
            if (sufficient && best.slug != worst.slug) {
                val bestTags = hashtagsOf(best.slug)
                val worstTags = hashtagsOf(worst.slug)
                if (!bestTags.isNullOrEmpty() && !worstTags.isNullOrEmpty() && bestTags != worstTags) {
                    suggestedHashtags = bestTags
                    suggestionEvents++
                }
            }

            var suggestedHour: String? = null
            val withHour = groupRows.filter { it.hour.isNotBlank() }
            if (sufficient && withHour.size >= MIN_PER_GROUP) {
                val buckets = LinkedHashMap<String, MutableList<Double>>()
                for (row in withHour) {
                    buckets.getOrPut(hourBucket(row.hour)) { mutableListOf() } += row.retentionPct
                }
                val averages = buckets.entries
                    .filter { it.value.size >= MIN_PER_GROUP }
                    .associate { it.key to it.value.average() }
                val bestHour = averages.entries.maxByOrNull { it.value }?.key
                if (bestHour != null) {
                    suggestedHour = bestHour
                    suggestionEvents++
                }
            }

            OptimizationGroup(
                account = key.first,
                platform = key.second,
                rows = groupRows.size,
                avgViews = oneDecimal(groupRows.map { it.views }.average()),
                avgRetention = oneDecimal(groupRows.map { it.retentionPct }.average()),
                bestSlug = best.slug,
                bestRetention = best.retentionPct,
                worstSlug = worst.slug,
                worstRetention = worst.retentionPct,
                suggestedHashtags = suggestedHashtags,
                suggestedHour = suggestedHour,
            )
        }

        if (rows.isEmpty()) {
            findings += OptimizationFinding(
                severity = "AVISO",
                rule = "O5-sin-datos",
                detail = "no rows in metricas.csv — the optimizer starts when you publish: " +
                    "one row per video (schema in the CSV header; `hora` is optional column 10)",
            )
        }

        val fails = findings.count { it.severity == "FAIL" }
        return OptimizationReport(
            summary = OptimizationSummary(
                rows = rows.size,
                groups = groups.size,
                suggestions = suggestionEvents,
                fails = fails,
                warnings = findings.size - fails,
            ),
            groups = groups,
            findings = findings,
        )
    }

    companion object {
        const val MIN_ROWS = 10
        const val MIN_PER_GROUP = 3
        const val UNKNOWN_ACCOUNT = "(unknown-account)"

        /**
         * Parses the metrics CSV with the legacy tolerance: comment
         * lines removed first, header-driven columns, at most one
         * extra trailing column (the optional `hora`), numeric
         * `views`/`retencion_pct` per row. Malformed rows fail
         * `O1-fila-malformada` with their filtered line number.
         */
        fun parseMetrics(csvText: String): Pair<List<MetricRow>, List<OptimizationFinding>> {
            val lines = csvText.lineSequence()
                .filter { !it.startsWith("#") }
                .toList()
            if (lines.isEmpty()) return emptyList<MetricRow>() to emptyList()
            val base = lines.first().split(",").map { it.trim() }
            val rows = mutableListOf<MetricRow>()
            val errors = mutableListOf<OptimizationFinding>()
            for ((index, line) in lines.drop(1).withIndex()) {
                val lineNumber = index + 2
                val cells = line.split(",").map { it.trim() }
                if (cells.all { it.isEmpty() }) continue
                val extra = cells.size - base.size
                if (extra > 1) {
                    errors += OptimizationFinding(
                        severity = "FAIL",
                        rule = "O1-fila-malformada",
                        detail = "metricas.csv line $lineNumber: $extra extra columns " +
                            "(the only optional one is hora)",
                    )
                    continue
                }
                fun field(name: String): String {
                    val column = base.indexOf(name)
                    return if (column >= 0 && column < cells.size) cells[column] else ""
                }
                val views = field("views").toDoubleOrNull()?.toInt()
                val retention = field("retencion_pct").toDoubleOrNull()
                if (views == null || retention == null) {
                    errors += OptimizationFinding(
                        severity = "FAIL",
                        rule = "O1-fila-malformada",
                        detail = "metricas.csv line $lineNumber: views/retention not numeric",
                    )
                    continue
                }
                rows += MetricRow(
                    slug = field("slug"),
                    platform = field("plataforma"),
                    views = views,
                    retentionPct = retention,
                    hour = if (extra == 1) cells[base.size] else "",
                )
            }
            return rows to errors
        }

        /** The `HH:00` bucket of a publication time string. */
        fun hourBucket(hour: String): String = hour.take(2) + ":00"

        private fun oneDecimal(value: Double): Double = round(value * 10) / 10

        private fun hashtagsOf(salidasDir: Path, slug: String): List<String>? {
            val file = salidasDir.resolve(slug).resolve("publish").resolve("publish-kit.json")
            if (!Files.isRegularFile(file)) return null
            val root = runCatching {
                Json.parseToJsonElement(Files.readString(file)) as? JsonObject
            }.getOrNull() ?: return null
            val tags = root["hashtags"] as? JsonArray ?: return null
            return tags.mapNotNull { ((it as? JsonPrimitive)?.contentOrNull) }
        }

        private fun accountBySlug(salidasDir: Path): Map<String, String> {
            if (!Files.isDirectory(salidasDir)) return emptyMap()
            val kits = Files.list(salidasDir).use { stream ->
                stream
                    .filter { Files.isDirectory(it) }
                    .sorted()
                    .toList()
                    .mapNotNull { dir ->
                        val file = dir.resolve("publish").resolve("publish-kit.json")
                        if (Files.isRegularFile(file)) dir.fileName.toString() to file else null
                    }
            }
            val out = mutableMapOf<String, String>()
            for ((folder, file) in kits) {
                val root = runCatching {
                    Json.parseToJsonElement(Files.readString(file)) as? JsonObject
                }.getOrNull() ?: continue
                val slug = ((root["slug"]) as? JsonPrimitive)?.contentOrNull
                    ?.takeIf { it.isNotBlank() } ?: folder
                out[slug] = ((root["cuenta"]) as? JsonPrimitive)?.contentOrNull ?: ""
            }
            return out
        }
    }
}
