package com.rotalex.videostudio.core.engine.learn

import com.rotalex.videostudio.core.domain.RadarMetricRow
import com.rotalex.videostudio.core.domain.VideoRecipe
import kotlinx.serialization.Serializable
import kotlin.math.round

/**
 * Per-recipe learning signals. Every signal is `null` when its
 * source data is unavailable (missing CSV column, or no views
 * to divide by) — never zero-invented.
 */
@Serializable
data class RecipeSignals(
    val retentionPct: Double? = null,
    val sendsPer1kViews: Double? = null,
    val savesPer1kViews: Double? = null,
    val followersPer1kViews: Double? = null,
)

/** One recipe with its computed signals and verdict. */
@Serializable
data class RecipeLearnEntry(
    val account: String,
    val slug: String,
    val rows: Int,
    val views: Int,
    val signals: RecipeSignals,
    val verdict: String,
)

/** Metric rows that no recipe could be joined to, by slug. */
@Serializable
data class UnattributedSlug(
    val slug: String,
    val rows: Int,
    val views: Int,
)

/**
 * A hook-library proposal: promoting a recipe's hook for human
 * review. Proposals are data a human applies by hand; the loop
 * itself never edits scripts or bibles.
 */
@Serializable
data class HookProposal(
    val hookText: String,
    val account: String,
    val slug: String,
    val verdict: String,
    val signals: RecipeSignals,
)

/**
 * A same-account recipe pair comparison. `attributable` only
 * when the pair differs in exactly one non-null dimension;
 * otherwise `confounded` with every differing dimension listed.
 */
@Serializable
data class LearnComparison(
    val account: String,
    val slugA: String,
    val slugB: String,
    val verdict: String,
    val dimension: String? = null,
    val differingDimensions: List<String> = emptyList(),
    val deltas: Map<String, Double> = emptyMap(),
)

/**
 * The full script-metrics loop report. `applied` is always
 * `false`: learning output is a proposal a human applies
 * outside this loop, never an automatic edit.
 */
@Serializable
data class LearnReport(
    val recipes: List<RecipeLearnEntry>,
    val comparisons: List<LearnComparison>,
    val unattributed: List<UnattributedSlug>,
    val proposals: List<HookProposal>,
    val applied: Boolean = false,
)

/**
 * The script-metrics learning loop (idea 52): joins metric
 * rows to recipes by `(account, slug)`, computes per-recipe
 * signals, applies the [DecisionRules] verdicts, compares
 * same-account recipes one variable at a time, and proposes
 * winning hooks. Pure computation over already-read inputs;
 * callers own every file read and write.
 */
object LearnLoop {
    fun evaluate(
        recipes: List<VideoRecipe>,
        rows: List<RadarMetricRow>,
        rules: DecisionRules,
    ): LearnReport {
        val recipesBySlug = recipes.groupBy { it.slug }
        val rowsBySlug = rows.groupBy { it.slug }
        val attributedSlugs = recipesBySlug.filterValues { it.size == 1 }.keys
        val unattributed =
            rowsBySlug
                .entries
                .filter { (slug, _) -> slug !in attributedSlugs }
                .map { (slug, slugRows) ->
                    UnattributedSlug(slug = slug, rows = slugRows.size, views = slugRows.sumOf { it.views })
                }.sortedBy { it.slug }
        val scored =
            recipes
                .sortedWith(compareBy<VideoRecipe> { it.account }.thenBy { it.slug })
                .map { recipe ->
                    val recipeRows =
                        if (recipe.slug in attributedSlugs) {
                            rowsBySlug[recipe.slug].orEmpty()
                        } else {
                            emptyList()
                        }
                    ScoredRecipe(recipe, entryFor(recipe, recipeRows, rules))
                }
        return LearnReport(
            recipes = scored.map { it.entry },
            comparisons = comparisonsFor(scored),
            unattributed = unattributed,
            proposals =
                scored.mapNotNull { scoredRecipe ->
                    val entry = scoredRecipe.entry
                    val hook = scoredRecipe.recipe.hookText
                    if (entry.verdict == VERDICT_PROMOTE && hook != null) {
                        HookProposal(
                            hookText = hook,
                            account = entry.account,
                            slug = entry.slug,
                            verdict = entry.verdict,
                            signals = entry.signals,
                        )
                    } else {
                        null
                    }
                },
            applied = false,
        )
    }

    private data class ScoredRecipe(
        val recipe: VideoRecipe,
        val entry: RecipeLearnEntry,
    )

    private fun entryFor(
        recipe: VideoRecipe,
        rows: List<RadarMetricRow>,
        rules: DecisionRules,
    ): RecipeLearnEntry {
        val views = rows.sumOf { it.views }
        val signals = signalsFor(rows, views)
        return RecipeLearnEntry(
            account = recipe.account,
            slug = recipe.slug,
            rows = rows.size,
            views = views,
            signals = signals,
            verdict = verdictFor(rows.size, views, signals, rules),
        )
    }

    private fun signalsFor(
        rows: List<RadarMetricRow>,
        views: Int,
    ): RecipeSignals {
        if (views <= 0) return RecipeSignals()
        val weightedRetention = rows.sumOf { it.retentionPct * it.views } / views
        return RecipeSignals(
            retentionPct = round3(weightedRetention),
            sendsPer1kViews = round3(rows.sumOf { it.shares } * PER_1K / views),
            savesPer1kViews =
                rows
                    .takeIf { list -> list.all { it.guardados != null } }
                    ?.let { round3(it.sumOf { row -> row.guardados ?: 0 } * PER_1K / views) },
            followersPer1kViews =
                rows
                    .takeIf { list -> list.all { it.seguidores != null } }
                    ?.let { round3(it.sumOf { row -> row.seguidores ?: 0 } * PER_1K / views) },
        )
    }

    private fun verdictFor(
        rowCount: Int,
        views: Int,
        signals: RecipeSignals,
        rules: DecisionRules,
    ): String {
        val checks =
            listOf(
                signals.retentionPct?.let { it to (rules.retentionPromote to rules.retentionKill) },
                signals.sendsPer1kViews?.let { it to (rules.sendsPromote to rules.sendsKill) },
                signals.savesPer1kViews?.let { it to (rules.savesPromote to rules.savesKill) },
                signals.followersPer1kViews?.let { it to (rules.followersPromote to rules.followersKill) },
            ).filterNotNull()
        val insufficient =
            views < rules.minViews || rowCount < rules.minSamples || checks.isEmpty()
        val anyPromote = checks.any { (value, limits) -> value >= limits.first }
        val anyKill = checks.any { (value, limits) -> value <= limits.second }
        return when {
            insufficient -> VERDICT_INSUFFICIENT
            anyKill && !anyPromote -> VERDICT_KILL
            anyPromote && !anyKill -> VERDICT_PROMOTE
            else -> VERDICT_KEEP
        }
    }

    private fun comparisonsFor(scored: List<ScoredRecipe>): List<LearnComparison> {
        val comparisons = mutableListOf<LearnComparison>()
        for (group in scored.groupBy { it.recipe.account }.values) {
            val sorted = group.sortedBy { it.recipe.slug }
            for ((i, j) in pairIndices(sorted.size)) {
                comparisonBetween(sorted[i], sorted[j])?.let { comparisons += it }
            }
        }
        return comparisons
    }

    private fun pairIndices(size: Int): List<Pair<Int, Int>> {
        val pairs = mutableListOf<Pair<Int, Int>>()
        for (i in 0 until size) {
            for (j in i + 1 until size) {
                pairs += i to j
            }
        }
        return pairs
    }

    private fun comparisonBetween(
        first: ScoredRecipe,
        second: ScoredRecipe,
    ): LearnComparison? {
        val firstDims = dimensionsOf(first.recipe)
        val secondDims = dimensionsOf(second.recipe)
        val differing = DIMENSIONS.filter { firstDims.getValue(it) != secondDims.getValue(it) }
        val account = first.recipe.account

        fun confounded() =
            LearnComparison(
                account = account,
                slugA = first.recipe.slug,
                slugB = second.recipe.slug,
                verdict = VERDICT_CONFOUNDED,
                differingDimensions = differing,
            )
        return when {
            differing.isEmpty() -> null
            differing.size != 1 -> confounded()
            firstDims.getValue(differing.single()) == null -> confounded()
            secondDims.getValue(differing.single()) == null -> confounded()
            else ->
                LearnComparison(
                    account = account,
                    slugA = first.recipe.slug,
                    slugB = second.recipe.slug,
                    verdict = VERDICT_ATTRIBUTABLE,
                    dimension = differing.single(),
                    differingDimensions = differing,
                    deltas = signalDeltas(first.entry.signals, second.entry.signals),
                )
        }
    }

    private fun round3(value: Double): Double = round(value * PER_1K) / PER_1K

    const val VERDICT_PROMOTE: String = "promote"
    const val VERDICT_KEEP: String = "keep"
    const val VERDICT_KILL: String = "kill"
    const val VERDICT_INSUFFICIENT: String = "insufficient-data"
    const val VERDICT_ATTRIBUTABLE: String = "attributable"
    const val VERDICT_CONFOUNDED: String = "confounded"
}

private const val PER_1K: Double = 1000.0
private const val SHORT_BUCKET_MAX: Double = 20.0
private const val MEDIUM_BUCKET_MAX: Double = 45.0
private val DIMENSIONS = listOf("hookText", "preset", "voiceId", "musicTrack", "durationBucket")

private fun dimensionsOf(recipe: VideoRecipe): Map<String, String?> =
    mapOf(
        "hookText" to recipe.hookText,
        "preset" to dominantPreset(recipe),
        "voiceId" to recipe.voiceId,
        "musicTrack" to recipe.musicTrack,
        "durationBucket" to durationBucket(recipe.durationS),
    )

private fun dominantPreset(recipe: VideoRecipe): String? {
    val counts =
        recipe.beats
            .mapNotNull { it.onScreen?.takeIf { name -> name.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
    return counts.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .firstOrNull()
        ?.key
}

private fun durationBucket(durationS: Double?): String? =
    when {
        durationS == null -> null
        durationS < SHORT_BUCKET_MAX -> "short"
        durationS < MEDIUM_BUCKET_MAX -> "medium"
        else -> "long"
    }

private fun signalDeltas(
    first: RecipeSignals,
    second: RecipeSignals,
): Map<String, Double> {
    val deltas = linkedMapOf<String, Double>()

    fun add(
        name: String,
        firstValue: Double?,
        secondValue: Double?,
    ) {
        if (firstValue != null && secondValue != null) {
            deltas[name] = round3(firstValue - secondValue)
        }
    }
    add("retentionPct", first.retentionPct, second.retentionPct)
    add("sendsPer1kViews", first.sendsPer1kViews, second.sendsPer1kViews)
    add("savesPer1kViews", first.savesPer1kViews, second.savesPer1kViews)
    add("followersPer1kViews", first.followersPer1kViews, second.followersPer1kViews)
    return deltas
}
