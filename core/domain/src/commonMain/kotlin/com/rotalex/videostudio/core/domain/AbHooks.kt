package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * The word-filter (T13) and bible (T14) verdict of one candidate
 * hook text in an account voice.
 */
@Serializable
data class AbHookCheck(
    val blockingTerms: List<String> = emptyList(),
    val forbiddenPhrases: List<String> = emptyList(),
    val avoidedVocab: List<String> = emptyList(),
    val lengthOk: Boolean = true,
    val words: Int = 0,
    val ok: Boolean = true,
)

/**
 * One validated A/B variant proposal: hook text taken from another
 * script of the matrix ([crossVoice] when it comes from another
 * account) with its checks.
 */
@Serializable
data class AbHookVariant(
    val text: String,
    val origin: String,
    val crossVoice: Boolean = false,
    val checks: AbHookCheck,
)

/**
 * The A/B experiment of one script: its real hook and the validated
 * variant proposals.
 */
@Serializable
data class AbExperiment(
    val slug: String,
    val account: String = "",
    val original: String = "",
    val variants: List<AbHookVariant> = emptyList(),
)

/**
 * One A/B finding. Rule ids (`AB1-cruza-voz`, `AB2-sin-pool`) are
 * the legacy machine ids.
 */
@Serializable
data class AbFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * Aggregate counts of an A/B run.
 */
@Serializable
data class AbSummary(
    val scripts: Int,
    val withVariants: Int,
    val totalVariants: Int,
)

/**
 * The A/B outcome for a script corpus.
 */
@Serializable
data class AbReport(
    val summary: AbSummary,
    val experiments: List<AbExperiment>,
    val findings: List<AbFinding>,
)
