package com.rotalex.videostudio.core.engine.collision

import com.rotalex.videostudio.core.domain.CollisionPair
import com.rotalex.videostudio.core.domain.CollisionReport
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.script.normalizeLegacyText
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import com.rotalex.videostudio.core.engine.vault.DifflibRatio
import kotlin.math.round

/**
 * One prepared script of the collision corpus.
 */
data class CollisionScriptInput(
    val slug: String,
    val account: String,
    val script: Script,
)

/**
 * Topic collision checker (legacy T15): every pair of official
 * scripts is scored by the maximum of four independent metrics —
 * full-text writing ratio, content-token Jaccard, hook ratio and
 * topic Jaccard — because if any metric shouts, it shouts. Calibrated
 * thresholds: warning ≥ 0.42, clash ≥ 0.55 over the rounded score.
 */
class CollisionChecker {

    private data class Prepared(
        val slug: String,
        val account: String,
        val fullText: String,
        val tokens: Set<String>,
        val hook: String,
        val topicTokens: Set<String>,
    )

    fun check(
        scripts: List<CollisionScriptInput>,
        warningThreshold: Double = DEFAULT_WARNING_THRESHOLD,
        clashThreshold: Double = DEFAULT_CLASH_THRESHOLD,
    ): CollisionReport {
        val prepared = scripts.map { input -> prepare(input.slug, input.script) }
        val pairs = mutableListOf<CollisionPair>()
        for (i in prepared.indices) {
            for (j in i + 1 until prepared.size) {
                val (sim, via) = similarity(prepared[i], prepared[j])
                pairs += CollisionPair(
                    a = prepared[i].slug,
                    b = prepared[j].slug,
                    accountA = prepared[i].account,
                    accountB = prepared[j].account,
                    sim = round3(sim),
                    via = via,
                )
            }
        }
        val sorted = pairs.sortedByDescending { it.sim }
        return CollisionReport(
            pairs = sorted,
            clashes = sorted.filter { it.sim >= clashThreshold },
            warnings = sorted.filter { it.sim >= warningThreshold && it.sim < clashThreshold },
            warningThreshold = warningThreshold,
            clashThreshold = clashThreshold,
        )
    }

    private fun prepare(slug: String, script: Script): Prepared {
        val parts = mutableListOf(script.topic)
        for (beat in script.beats) {
            parts += beat.voice
            parts += beat.onText ?: ""
        }
        val fullText = normalizeLegacyText(parts.joinToString(" "))
        val first = script.beats.firstOrNull()
        return Prepared(
            slug = slug,
            account = script.account,
            fullText = fullText,
            tokens = SeriesPlanner.contentTokens(fullText).toSet(),
            hook = normalizeLegacyText("${first?.voice.orEmpty()} ${first?.onText.orEmpty()}"),
            topicTokens = SeriesPlanner.contentTokens(script.topic).toSet(),
        )
    }

    /** (max metric, winning metric) with legacy first-max tie order. */
    private fun similarity(first: Prepared, second: Prepared): Pair<Double, String> {
        val metrics = listOf(
            "redaccion" to DifflibRatio.ratio(first.fullText, second.fullText),
            "vocabulario" to jaccard(first.tokens, second.tokens),
            "hook" to DifflibRatio.ratio(first.hook, second.hook),
            "tema" to jaccard(first.topicTokens, second.topicTokens),
        )
        var best = metrics.first()
        for (candidate in metrics.drop(1)) {
            if (candidate.second > best.second) best = candidate
        }
        return best.second to best.first
    }

    companion object {
        const val DEFAULT_WARNING_THRESHOLD = 0.42
        const val DEFAULT_CLASH_THRESHOLD = 0.55

        fun jaccard(first: Set<String>, second: Set<String>): Double {
            if (first.isEmpty() || second.isEmpty()) return 0.0
            return first.intersect(second).size.toDouble() / first.union(second).size
        }

        private fun round3(value: Double): Double = round(value * 1000) / 1000
    }
}
