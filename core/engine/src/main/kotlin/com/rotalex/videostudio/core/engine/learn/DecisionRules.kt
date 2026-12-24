package com.rotalex.videostudio.core.engine.learn

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Thrown when the workspace decision-rules file is malformed
 * or fails validation. The message always names the offending
 * field; there is never a silent fallback to defaults.
 */
class LearnRulesException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Decision thresholds for the script-metrics loop (idea 52),
 * persisted as `fabrica-guiones/reglas-decision.json`. A
 * missing file means [DEFAULT]; a present file overrides the
 * default field by field. Rates are per 1k views except
 * retention, which is a percentage. A signal at-or-above its
 * promote cutoff counts toward `promote`; at-or-below its kill
 * cutoff counts toward `kill`.
 */
@Serializable
data class DecisionRules(
    val schemaVersion: Int = SCHEMA_VERSION,
    val minViews: Double = 1000.0,
    val minSamples: Int = 3,
    val retentionPromote: Double = 50.0,
    val retentionKill: Double = 30.0,
    val sendsPromote: Double = 5.0,
    val sendsKill: Double = 1.0,
    val savesPromote: Double = 5.0,
    val savesKill: Double = 1.0,
    val followersPromote: Double = 2.0,
    val followersKill: Double = 0.0,
) {
    companion object {
        const val SCHEMA_VERSION: Int = 1

        /** The documented in-code defaults when no workspace file exists. */
        val DEFAULT: DecisionRules = DecisionRules()
    }
}

/**
 * Loads the workspace decision rules: the documented default
 * when `reglas-decision.json` is absent, else the strictly
 * decoded file validated field by field. Malformed content is
 * a [LearnRulesException] naming the field — never a silent
 * fallback to defaults.
 */
object DecisionRulesLoader {
    private val strictJson =
        Json {
            ignoreUnknownKeys = false
            encodeDefaults = true
        }

    fun load(workspaceRoot: Path): DecisionRules {
        val file = workspaceRoot.resolve("fabrica-guiones").resolve("reglas-decision.json")
        if (!Files.isRegularFile(file)) return DecisionRules.DEFAULT
        val text =
            try {
                Files.readString(file)
            } catch (error: IOException) {
                throw LearnRulesException("could not read decision rules", error)
            }
        val rules =
            try {
                strictJson.decodeFromString<DecisionRules>(text)
            } catch (error: SerializationException) {
                throw LearnRulesException("malformed decision rules: ${error.message}", error)
            }
        validateDecisionRules(rules)
        return rules
    }
}

/** Validates one ruleset, naming the first offending field. */
fun validateDecisionRules(rules: DecisionRules) {
    val error =
        when {
            rules.schemaVersion != DecisionRules.SCHEMA_VERSION ->
                "schemaVersion must be ${DecisionRules.SCHEMA_VERSION}"
            !rules.minViews.isFinite() || rules.minViews < 0.0 ->
                "minViews must be a finite number >= 0"
            rules.minSamples < 1 -> "minSamples must be >= 1"
            else ->
                signalError("retention", rules.retentionPromote, rules.retentionKill)
                    ?: signalError("sends", rules.sendsPromote, rules.sendsKill)
                    ?: signalError("saves", rules.savesPromote, rules.savesKill)
                    ?: signalError("followers", rules.followersPromote, rules.followersKill)
        }
    if (error != null) throw LearnRulesException(error)
}

private fun signalError(
    name: String,
    promote: Double,
    kill: Double,
): String? =
    when {
        !promote.isFinite() || promote < 0.0 -> "${name}Promote must be a finite number >= 0"
        !kill.isFinite() || kill < 0.0 -> "${name}Kill must be a finite number >= 0"
        kill > promote -> "${name}Kill must not exceed ${name}Promote"
        else -> null
    }
