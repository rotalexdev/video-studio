package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.Recipe
import com.rotalex.videostudio.core.domain.SceneCue
import kotlin.math.roundToInt

/**
 * Per-account recipes (legacy T4): one edit joins the account
 * theme, a retiming (uniform gap between beat windows, hook and
 * cta stretched, window durations otherwise preserved so the
 * voice always fits) and default stacked cards.
 */
fun recipeForAccount(account: String?, recipes: List<Recipe>): Recipe? {
    if (account.isNullOrBlank()) return null
    return recipes.firstOrNull { it.name == account }
}

/**
 * Applies [recipe] to [cues] at [fps]: sequential retiming from
 * frame 0 — first cue stretched by `hookPlusS`, last by
 * `ctaPlusS`, `gapS` seconds between consecutive cues — then
 * stacking entries appended (`*` targets every cue, deduped).
 */
fun applyRecipeFrames(
    cues: List<SceneCue>,
    recipe: Recipe,
    fps: Int = 30,
): List<SceneCue> {
    if (cues.isEmpty()) return cues
    val sorted = cues.sortedBy { it.startFrame }
    val gapFrames = (recipe.retiming.gapS * fps).roundToInt().coerceAtLeast(0)
    val hookFrames = (recipe.retiming.hookPlusS * fps).roundToInt().coerceAtLeast(0)
    val ctaFrames = (recipe.retiming.ctaPlusS * fps).roundToInt().coerceAtLeast(0)

    val retimed = mutableListOf<SceneCue>()
    var cursor = 0
    sorted.forEachIndexed { index, cue ->
        val duration = cue.endFrame - cue.startFrame + 1
        val extra = when (index) {
            0 -> hookFrames
            sorted.lastIndex -> ctaFrames
            else -> 0
        }
        val start = cursor
        val end = start + duration + extra - 1
        retimed += cue.copy(startFrame = start, endFrame = end)
        cursor = end + 1 + gapFrames
    }

    if (recipe.stacking.isEmpty()) return retimed
    return retimed.map { cue ->
        val additions = recipe.stacking
            .filter { it.target == "*" || it.target == cue.beatId }
            .map { it.card }
            .filter { it.isNotBlank() }
        if (additions.isEmpty()) {
            cue
        } else {
            cue.copy(stack = (cue.stack + additions).distinct())
        }
    }
}
