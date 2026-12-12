package com.rotalex.videostudio.core.engine.dub

import com.rotalex.videostudio.core.domain.DubFinding
import com.rotalex.videostudio.core.domain.DubPlanReport
import com.rotalex.videostudio.core.domain.DubScore
import com.rotalex.videostudio.core.domain.DubSlugPlan
import com.rotalex.videostudio.core.engine.script.BibleLintService
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.round

/**
 * Dub planner (legacy T36): decides WHAT to dub. Performance score
 * per slug = mean retention × log10(mean views + 1) from
 * `metricas.csv`; already-dubbed languages come from
 * `guiones-dub/`; the plan proposes candidate languages for slugs
 * at or above the threshold (P50/P75 inclusive percentile of the
 * scored pool, or an explicit score). Informative gate: no FAILs.
 */
class DubPlanner {

    fun analyzePayload(payloadRoot: Path, thresholdArg: String = "P50"): DubPlanReport {
        val fabrica = payloadRoot.resolve("fabrica-guiones")
        val metricsFile = fabrica.resolve("metricas").resolve("metricas.csv")
        val scores = if (Files.isRegularFile(metricsFile)) {
            scoresFromMetrics(Files.readString(metricsFile))
        } else {
            emptyMap()
        }
        val dubbed = dubbedBySlug(fabrica.resolve("guiones-dub"))
        return plan(scores, dubbed, thresholdArg)
    }

    fun plan(
        scores: Map<String, DubScore>,
        dubbed: Map<String, Set<String>>,
        thresholdArg: String = "P50",
    ): DubPlanReport {
        val sortedScores = scores.values.map { it.score }.sorted()
        val threshold = thresholdFor(thresholdArg, sortedScores)

        val slugs = (scores.keys + dubbed.keys).sorted()
        val rows = slugs.map { slug ->
            val scoreData = scores[slug]
            val current = dubbed[slug].orEmpty().sorted()
            if (scoreData == null) {
                DubSlugPlan(
                    slug = slug,
                    state = "no-performance-data",
                    currentLanguages = current,
                )
            } else {
                val proposed = CANDIDATES.filter { language ->
                    language !in current && scoreData.score >= threshold
                }
                DubSlugPlan(
                    slug = slug,
                    state = when {
                        current.isNotEmpty() -> "already-dubbed"
                        proposed.isNotEmpty() -> "proposed"
                        else -> "below-threshold"
                    },
                    retProm = scoreData.retProm,
                    viewsProm = scoreData.viewsProm,
                    score = scoreData.score,
                    rows = scoreData.rows,
                    currentLanguages = current,
                    proposedLanguages = proposed,
                )
            }
        }

        val findings = mutableListOf<DubFinding>()
        if (scores.isEmpty()) {
            findings += DubFinding(
                "AVISO",
                "D0-sin-datos",
                "no rows in metricas.csv: no performance score — the planner does not guess. " +
                    "Publish, record rows (T9) and retry.",
            )
        }
        val proposedCount = rows.count { it.proposedLanguages.isNotEmpty() }
        if (scores.isNotEmpty() && proposedCount > 0) {
            findings += DubFinding(
                "AVISO",
                "D1-plan-listo",
                "$proposedCount slug(s) clear the threshold " +
                    "($thresholdArg: score >= ${oneDecimal(threshold)}) — " +
                    "review proposals and run dub build for the chosen ones",
            )
        }

        return DubPlanReport(
            threshold = oneDecimal(threshold),
            candidates = CANDIDATES,
            plan = rows,
            findings = findings,
        )
    }

    companion object {
        val CANDIDATES = listOf("pt-BR", "en-US", "es-419")

        private val LANGUAGE_ALIASES = mapOf(
            "ptbr" to "pt-BR",
            "enus" to "en-US",
            "es419" to "es-419",
            "pt" to "pt-BR",
            "en" to "en-US",
        )

        /**
         * Parses the metrics CSV positionally (slug col 2, views col 4,
         * retention col 8), skipping comments, the header row, short
         * rows and non-numeric rows — exactly the legacy tolerance.
         */
        fun scoresFromMetrics(csvText: String): Map<String, DubScore> {
            val bySlug = mutableMapOf<String, MutableList<Pair<Double, Int>>>()
            for (line in csvText.lineSequence()) {
                if (line.startsWith("#")) continue
                val cells = line.split(",")
                if (cells.isEmpty()) continue
                if (cells[0].trim().lowercase() == "fecha") continue
                if (cells.size < 8) continue
                val slug = cells[1].trim()
                val views = cells[3].trim().toDoubleOrNull()?.toInt() ?: continue
                val retention = cells[7].trim().toDoubleOrNull() ?: continue
                bySlug.getOrPut(slug) { mutableListOf() } += retention to views
            }
            return bySlug.mapValues { (_, pairs) ->
                val retProm = pairs.map { it.first }.average()
                val viewsProm = pairs.map { it.second }.average()
                DubScore(
                    retProm = oneDecimal(retProm),
                    viewsProm = oneDecimal(viewsProm),
                    score = oneDecimal(retProm * log10(viewsProm + 1)),
                    rows = pairs.size,
                )
            }
        }

        /**
         * Inclusive percentile (CPython `statistics.quantiles` with
         * method='inclusive'): linear interpolation over the sorted
         * pool at position q*(n-1).
         */
        fun percentileInclusive(sortedValues: List<Double>, percentile: Int): Double {
            if (sortedValues.isEmpty()) return 0.0
            if (sortedValues.size == 1) return sortedValues.single()
            val position = percentile / 100.0 * (sortedValues.size - 1)
            val lower = floor(position).toInt()
            val upper = minOf(lower + 1, sortedValues.lastIndex)
            val fraction = position - lower
            return sortedValues[lower] + fraction * (sortedValues[upper] - sortedValues[lower])
        }

        fun thresholdFor(thresholdArg: String, sortedScores: List<Double>): Double {
            val upper = thresholdArg.uppercase()
            return when {
                upper == "P50" || upper == "P75" ->
                    percentileInclusive(sortedScores, if (upper == "P50") 50 else 75)
                thresholdArg.replaceFirst(".", "").let { numeric ->
                    numeric.isNotEmpty() && numeric.all { it.isDigit() }
                } -> thresholdArg.toDoubleOrNull() ?: 0.0
                else -> 0.0
            }
        }

        /**
         * Dub language of a `guion-<base>-dub<lang>.yaml` file name,
         * canonicalized through the legacy alias table (unknown codes
         * pass through lowercased).
         */
        fun languageOf(fileName: String): String? {
            val base = fileName.removeSuffix(".yaml")
            if ("-dub" !in base) return null
            val lang = base.substringAfterLast("-dub").lowercase()
            return LANGUAGE_ALIASES[lang] ?: lang
        }

        private fun dubbedBySlug(dubsDir: Path): Map<String, Set<String>> {
            if (!Files.isDirectory(dubsDir)) return emptyMap()
            val files = Files.list(dubsDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { name ->
                        val fileName = name.fileName.toString()
                        fileName.startsWith("guion") && "-dub" in fileName && fileName.endsWith(".yaml")
                    }
                    .sorted()
                    .toList()
            }
            val out = mutableMapOf<String, MutableSet<String>>()
            for (file in files) {
                val fileName = file.fileName.toString()
                val language = languageOf(fileName) ?: fileName
                val stem = fileName.removePrefix("guion-").removeSuffix(".yaml")
                val originBase = stem.substringBeforeLast("-dub", stem)
                val originSlug = BibleLintService.slugOf("guion-$originBase.yaml")
                out.getOrPut(originSlug) { mutableSetOf() } += language
            }
            return out
        }

        private fun oneDecimal(value: Double): Double = round(value * 10) / 10
    }
}
