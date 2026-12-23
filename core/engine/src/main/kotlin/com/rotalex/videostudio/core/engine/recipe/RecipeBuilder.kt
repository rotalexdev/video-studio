package com.rotalex.videostudio.core.engine.recipe

import com.rotalex.videostudio.core.domain.RecipeBeat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.VideoRecipe
import com.rotalex.videostudio.core.engine.manifest.ManifestEntry
import kotlinx.serialization.Serializable

/** The outcome of building one [VideoRecipe]: the recipe plus every script/manifest conflict found. */
data class RecipeBuildResult(
    val recipe: VideoRecipe,
    val conflicts: List<String>,
)

/**
 * Aggregated outcome of a recipe build run (one package or
 * `--all`): built recipes, skipped package folders, and every
 * conflict reported along the way.
 */
@Serializable
data class RecipeBuildReport(
    val built: List<VideoRecipe> = emptyList(),
    val skipped: List<String> = emptyList(),
    val conflicts: List<String> = emptyList(),
)

/**
 * Builds one [VideoRecipe] from the already-typed [Script]
 * plus the parsed legacy manifest fields of [ManifestEntry]
 * (parsed by `ManifestIndex`; reused, never re-parsed here).
 * The script wins on conflict and every conflict is reported
 * in the result instead of being silently resolved. Absent
 * source data stays `null`.
 */
object RecipeBuilder {
    fun build(
        script: Script,
        entry: ManifestEntry,
        slug: String,
        engineVersion: String,
        createdAt: Long,
    ): RecipeBuildResult {
        val conflicts = mutableListOf<String>()
        val account = script.account.ifBlank { entry.account }
        if (script.account.isNotBlank() && entry.account.isNotBlank() && script.account != entry.account) {
            conflicts += "account: script '${script.account}' vs manifest '${entry.account}' (script wins)"
        }
        if (script.duration != null && entry.durationS != null && script.duration != entry.durationS) {
            conflicts += "durationS: script ${script.duration} vs manifest ${entry.durationS} (script wins)"
        }
        val scriptWpm = script.voiceWpm
        if (scriptWpm != null && entry.voiceWpm != null && scriptWpm.toDouble() != entry.voiceWpm) {
            conflicts += "voiceWpm: script $scriptWpm vs manifest ${entry.voiceWpm} (script wins)"
        }
        val firstBeat = script.beats.firstOrNull()
        val hookText = firstBeat?.let { it.onText.ifBlank { it.voice }.trim() }?.takeIf { it.isNotEmpty() }
        val recipe =
            VideoRecipe(
                slug = slug,
                account = account,
                style = script.style,
                topic = script.topic,
                scriptFile = entry.scriptFile.takeIf { it.isNotBlank() },
                scriptSha256 = entry.sha256,
                hookText = hookText,
                durationS = script.duration ?: entry.durationS,
                beats =
                    script.beats.map { beat ->
                        RecipeBeat(
                            id = beat.id,
                            role = beat.role,
                            tIn = beat.tIn,
                            tOut = beat.tOut,
                            onScreen = beat.onScreen,
                            cardParams = beat.cardParams,
                            continuityKey = beat.continuityKey,
                        )
                    },
                voiceId = entry.voiceId,
                voiceWpm = script.voiceWpm?.toDouble() ?: entry.voiceWpm ?: entry.wpmEst,
                voiceSpeed = entry.voiceSpeed,
                musicTrack = null,
                musicLicense = null,
                engineVersion = engineVersion,
                createdAt = createdAt,
            )
        return RecipeBuildResult(recipe, conflicts)
    }
}
