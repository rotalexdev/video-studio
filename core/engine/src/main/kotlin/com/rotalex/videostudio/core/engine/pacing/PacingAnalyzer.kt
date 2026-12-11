package com.rotalex.videostudio.core.engine.pacing

import com.rotalex.videostudio.core.domain.PacingAnalysis
import com.rotalex.videostudio.core.domain.PacingFinding
import com.rotalex.videostudio.core.domain.PacingReport
import com.rotalex.videostudio.core.domain.PacingSummary
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.ports.AccountStore
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.round
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * Structural pacing analysis (legacy T39): pre-render retention-risk
 * heuristics over the script shape only — hook length and estimated
 * duration, timeline coherence, numeric density, CTA closing and the
 * opening beat role. Rule ids, thresholds and the score formula match
 * the legacy tool exactly; findings are reported as `FAIL`/`AVISO`.
 *
 * The hook word limit comes from the account bible (`max_words`,
 * default 18), never re-decided here.
 */
class PacingAnalyzer(
    private val maxWordsProvider: (account: String) -> Int,
) {
    constructor(accounts: AccountStore) : this(
        maxWordsProvider = { account ->
            accounts.get(account)?.bible?.maxWords ?: DEFAULT_MAX_WORDS
        },
    )

    /**
     * Analyzes one script at the reference words-per-minute of its
     * account, returning the findings and the typed analysis.
     */
    fun analyze(slug: String, script: Script, wpmRef: Double): Pair<List<PacingFinding>, PacingAnalysis> {
        val findings = mutableListOf<PacingFinding>()
        fun fail(rule: String, detail: String) {
            findings += PacingFinding(severity = "FAIL", rule = rule, detail = detail)
        }
        fun warning(rule: String, detail: String) {
            findings += PacingFinding(severity = "AVISO", rule = rule, detail = detail)
        }

        val account = script.account
        val style = script.style.ifEmpty { slug.split("-").firstOrNull().orEmpty() }
        val beats = script.beats

        if (beats.isEmpty()) {
            fail("P2-sin-beats", "$slug: script has no beats")
            return findings to PacingAnalysis(slug = slug, score = 0, risk = "high")
        }

        val maxWords = maxWordsProvider(account)
        val hook = beats.first().voice
        val hookWords = hook.split(WHITESPACE)
            .count { token -> token.any { it.isLetterOrDigit() } }
        val hookSeconds = if (wpmRef > 0) hookWords / wpmRef * 60 else 0.0
        if (hookWords > maxWords) {
            fail(
                "P1-hook-largo",
                "$slug: hook with $hookWords words (bible $account: max $maxWords)",
            )
        } else if (hookSeconds > HOOK_MAX_S) {
            warning(
                "P1-hook-estimado",
                "$slug: hook estimated ${oneDecimal(hookSeconds)}s " +
                    "($hookWords words at ${wpmRef.toInt()} wpm) — the export gate " +
                    "cuts at ${HOOK_MAX_S}s with real audio",
            )
        }

        var prevEnd = 0.0
        for (beat in beats) {
            if (beat.tIn < prevEnd - 0.01) {
                fail(
                    "P2-timeline-rota",
                    "$slug/${beat.id}: t_in ${beat.tIn} < previous t_out $prevEnd",
                )
            }
            if (beat.tOut <= beat.tIn) {
                fail(
                    "P2-timeline-rota",
                    "$slug/${beat.id}: t_out ${beat.tOut} <= t_in ${beat.tIn}",
                )
            }
            val duration = beat.tOut - beat.tIn
            if (duration > BEAT_LONG_S) {
                warning(
                    "P2-beat-largo",
                    "$slug/${beat.id} (${beat.role}): ${oneDecimal(duration)}s planned — split or lighten",
                )
            }
            prevEnd = max(prevEnd, beat.tOut)
        }

        val numericShare = beats.count { beat -> beat.voice.any { it.isDigit() } }.toDouble() / beats.size
        if (numericShare > NUMERIC_DENSITY && style != "stat-rush") {
            val percent = round(numericShare * 100).toInt()
            warning(
                "P3-densidad",
                "$slug: $percent% of beats carry a number and the style is $style — " +
                    "the numeric style is stat-rush",
            )
        }

        val lastRole = beats.last().role
        if (CLOSING_ROLES.none { it in lastRole.lowercase() }) {
            warning(
                "P4-cierre",
                "$slug: last beat role is '$lastRole' — closing should be CTA " +
                    "(the native end screen is already UI)",
            )
        }

        val firstRole = beats.first().role
        if (HOOK_ROLES.none { it in firstRole.lowercase() }) {
            warning(
                "P5-hook-rol",
                "$slug: first beat role is '$firstRole' — bibles open with " +
                    "hook/myth/data, not warm-up",
            )
        }

        val fails = findings.count { it.severity == "FAIL" }
        val warnings = findings.size - fails
        val score = max(0, 100 - 10 * fails - 5 * warnings)
        val risk = when {
            score >= 90 -> "low"
            score >= 75 -> "medium"
            else -> "high"
        }
        return findings to PacingAnalysis(
            slug = slug,
            account = account,
            style = style,
            beats = beats.size,
            hookWords = hookWords,
            hookEstimatedS = twoDecimals(hookSeconds),
            plannedDurationS = oneDecimalValue(prevEnd),
            wpmRef = wpmRef,
            score = score,
            risk = risk,
            fails = fails,
            warnings = warnings,
        )
    }

    /**
     * Analyzes every script at its account reference wpm (fallback
     * [WPM_FALLBACK]) and aggregates the run summary.
     */
    fun analyzeAll(
        scripts: List<Pair<String, Script>>,
        wpmByAccount: Map<String, Double>,
    ): PacingReport {
        val analyses = LinkedHashMap<String, PacingAnalysis>()
        val findings = mutableListOf<PacingFinding>()
        for ((slug, script) in scripts) {
            val wpm = wpmByAccount[script.account] ?: WPM_FALLBACK
            val (scriptFindings, analysis) = analyze(slug, script, wpm)
            findings += scriptFindings
            analyses[slug] = analysis
        }
        val fails = findings.count { it.severity == "FAIL" }
        val average = if (analyses.isEmpty()) {
            0.0
        } else {
            oneDecimalValue(analyses.values.sumOf { it.score }.toDouble() / analyses.size)
        }
        return PacingReport(
            summary = PacingSummary(
                scripts = analyses.size,
                highRisk = analyses.values.count { it.risk == "high" },
                mediumRisk = analyses.values.count { it.risk == "medium" },
                averageScore = average,
                fails = fails,
                warnings = findings.size - fails,
            ),
            analyses = analyses,
            findings = findings,
        )
    }

    companion object {
        const val WPM_FALLBACK = 150.0
        const val DEFAULT_MAX_WORDS = 18
        const val HOOK_MAX_S = 3.0
        const val BEAT_LONG_S = 9.0
        const val NUMERIC_DENSITY = 0.60

        private val WHITESPACE = Regex("\\s+")
        private val HOOK_ROLES = listOf(
            "hook", "mito", "dato", "tension", "pregunta", "cifra",
            "definici", "promesa", "objecio",
        )
        private val CLOSING_ROLES = listOf("cta")

        /**
         * Reference wpm per account, derived from the current packages on
         * disk: for every `salidas/<pkg>/manifest.json` whose script file
         * still matches its recorded sha256, average `voz.wpm_est` per
         * account (rounded to one decimal). Malformed manifests are
         * skipped, exactly like the legacy tool.
         */
        fun wpmByAccount(payloadRoot: Path): Map<String, Double> {
            val fabrica = payloadRoot.resolve("fabrica-guiones")
            val salidas = fabrica.resolve("salidas")
            if (!Files.isDirectory(salidas)) return emptyMap()
            val grouped = mutableMapOf<String, MutableList<Double>>()
            val manifests = Files.list(salidas).use { stream ->
                stream
                    .filter { Files.isDirectory(it) }
                    .sorted()
                    .toList()
                    .mapNotNull { dir ->
                        val file = dir.resolve("manifest.json")
                        if (Files.isRegularFile(file)) file else null
                    }
            }
            for (manifest in manifests) {
                val root = runCatching {
                    Json.parseToJsonElement(Files.readString(manifest)) as? JsonObject
                }.getOrNull() ?: continue
                val guion = root["guion"] as? JsonObject ?: continue
                val account = guion.stringField("cuenta") ?: continue
                val file = guion.stringField("file") ?: continue
                val sha = guion.stringField("sha256") ?: continue
                val wpm = (root["voz"] as? JsonObject)?.doubleField("wpm_est") ?: continue
                val scriptFile = fabrica.resolve("guiones").resolve(file)
                if (!Files.isRegularFile(scriptFile)) continue
                if (sha256(scriptFile) != sha) continue
                grouped.getOrPut(account) { mutableListOf() } += wpm
            }
            return grouped.mapValues { (_, values) ->
                oneDecimalValue(values.sum() / values.size)
            }
        }

        private fun sha256(file: Path): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(Files.readAllBytes(file))
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun JsonObject.stringField(name: String): String? =
            ((this[name]) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

        private fun JsonObject.doubleField(name: String): Double? =
            ((this[name]) as? JsonPrimitive)?.doubleOrNull

        private fun oneDecimal(value: Double): String {
            val rounded = oneDecimalValue(value)
            val intPart = rounded.toInt()
            val tenth = round((rounded - intPart) * 10).toInt()
            return "$intPart.$tenth"
        }

        private fun oneDecimalValue(value: Double): Double = round(value * 10) / 10

        private fun twoDecimals(value: Double): Double = round(value * 100) / 100
    }
}
