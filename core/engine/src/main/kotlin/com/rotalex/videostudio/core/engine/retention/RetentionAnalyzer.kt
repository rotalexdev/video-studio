package com.rotalex.videostudio.core.engine.retention

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.RetentionAnalysis
import com.rotalex.videostudio.core.domain.RetentionBeat
import com.rotalex.videostudio.core.domain.RetentionFinding
import com.rotalex.videostudio.core.domain.RetentionReport
import com.rotalex.videostudio.core.domain.RetentionSummary
import kotlin.math.round

/**
 * Retention curve analysis (legacy T27): maps a per-second retention
 * CSV onto the beats of its script and reports the drop per beat, the
 * worst beat and a deterministic structural suggestion per beat role.
 * A drop strictly over [DROP_PCT] points inside one beat is a strong
 * drop (`R2-drop-fuerte`).
 */
class RetentionAnalyzer {

    /**
     * Analyzes one retention CSV text for [slug]. [beats] is the beat
     * list of the official script with that slug, or null when no
     * script matches (legacy `R1-slug-roto`).
     */
    fun analyze(
        slug: String,
        csvText: String,
        beats: List<Beat>?,
    ): Pair<List<RetentionFinding>, RetentionAnalysis?> {
        val findings = mutableListOf<RetentionFinding>()
        fun fail(rule: String, detail: String) {
            findings += RetentionFinding(severity = "FAIL", rule = rule, detail = detail)
        }

        val curve = mutableListOf<Pair<Int, Double>>()
        for (rawLine in csvText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val columns = line.split(",").map { it.trim() }
            if (columns.first().lowercase() == "segundo") continue
            val second = columns.firstOrNull()?.toDoubleOrNull()?.toInt()
            val pct = columns.getOrNull(1)?.toDoubleOrNull()
            if (second == null || pct == null) {
                val shown = columns.take(2).joinToString(", ", prefix = "[", postfix = "]")
                fail("R3-formato", "$slug.csv: malformed row: $shown")
                continue
            }
            curve += second to pct
        }
        curve.sortBy { it.first }

        if (curve.isEmpty()) {
            fail("R3-vacio", "$slug.csv: no valid rows (segundo,retencion_pct)")
            return findings to null
        }
        if (beats == null) {
            fail(
                "R1-slug-roto",
                "$slug.csv: slug '$slug' matches no official script — fix the CSV name",
            )
            return findings to null
        }

        val valuesByBeat = mutableMapOf<Int, MutableList<Double>>()
        for ((second, pct) in curve) {
            for ((index, beat) in beats.withIndex()) {
                val inWindow = beat.tIn <= second && second < beat.tOut
                val closesLast = index == beats.lastIndex && second == beat.tOut.toInt()
                if (inWindow || closesLast) {
                    valuesByBeat.getOrPut(index) { mutableListOf() } += pct
                    break
                }
            }
        }

        val beatResults = beats.mapIndexed { index, beat ->
            val values = valuesByBeat[index].orEmpty()
            if (values.isEmpty()) {
                RetentionBeat(id = beat.id, role = beat.role)
            } else {
                val drop = values.first() - values.last()
                if (drop > DROP_PCT) {
                    findings += RetentionFinding(
                        severity = "AVISO",
                        rule = "R2-drop-fuerte",
                        detail = "$slug/${beat.id} (${beat.role}): loses " +
                            "${formatPercent(drop)} pts " +
                            "(${formatPercent(values.first())}% -> ${formatPercent(values.last())}%) " +
                            "— ${suggestionFor(beat.role)}",
                    )
                }
                RetentionBeat(
                    id = beat.id,
                    role = beat.role,
                    pctStart = oneDecimal(values.first()),
                    pctEnd = oneDecimal(values.last()),
                    dropPoints = oneDecimal(drop),
                    secondsWithData = values.size,
                )
            }
        }

        val worst = beatResults
            .filter { it.dropPoints != null }
            .maxByOrNull { it.dropPoints ?: Double.NEGATIVE_INFINITY }
        return findings to RetentionAnalysis(
            slug = slug,
            rows = curve.size,
            finalRetentionPct = oneDecimal(curve.last().second),
            beats = beatResults,
            worstBeatId = worst?.id,
        )
    }

    /**
     * Analyzes every curve, aggregating the run summary. With no CSVs
     * at all the legacy tool reports the single `R0-sin-datos` aviso
     * (absence of data is not breakage).
     */
    fun analyzeAll(
        curves: List<Pair<String, String>>,
        beatsBySlug: Map<String, List<Beat>>,
    ): RetentionReport {
        val findings = mutableListOf<RetentionFinding>()
        val analyses = LinkedHashMap<String, RetentionAnalysis>()
        for ((slug, csvText) in curves) {
            val (csvFindings, analysis) = analyze(slug, csvText, beatsBySlug[slug])
            findings += csvFindings
            if (analysis != null) analyses[slug] = analysis
        }
        if (curves.isEmpty()) {
            findings += RetentionFinding(
                severity = "AVISO",
                rule = "R0-sin-datos",
                detail = "no retention CSVs in metricas/retencion/ — expected schema: " +
                    "<slug>.csv with columns segundo,retencion_pct (one point per platform second)",
            )
        }
        val fails = findings.count { it.severity == "FAIL" }
        return RetentionReport(
            summary = RetentionSummary(
                csvs = curves.size,
                analyzed = analyses.size,
                fails = fails,
                warnings = findings.size - fails,
            ),
            analyses = analyses,
            findings = findings,
        )
    }

    companion object {
        const val DROP_PCT = 20.0

        private val SUGGESTIONS = listOf(
            "hook" to "the hook loses: shorten the line to < 2s or open with the brutal fact (bible hook rule)",
            "dato" to "the fact loses: move the number to on_text and cut the voice to one line",
            "mito" to "the myth loses: state it faster, tension cannot last over 5s without a turn",
            "cta" to "the cta loses: move the CTA 2s earlier (the native end screen is already UI)",
            "verdad" to "the truth loses: split the beat into two shorter beats",
            "turn" to "the turn loses: move the turn earlier — the drop is pre-turn",
            "tension" to "the tension loses: shorten the build-up, enter the turn sooner",
        )

        const val DEFAULT_SUGGESTION =
            "cut the beat voice to ONE line and move the detail to on_text"

        /**
         * The structural suggestion for a beat role: the first legacy
         * keyword contained in the lowercased role wins.
         */
        fun suggestionFor(role: String): String {
            val lower = role.lowercase()
            for ((keyword, suggestion) in SUGGESTIONS) {
                if (keyword in lower) return suggestion
            }
            return DEFAULT_SUGGESTION
        }

        private fun oneDecimal(value: Double): Double = round(value * 10) / 10

        private fun formatPercent(value: Double): String = round(value).toInt().toString()
    }
}
