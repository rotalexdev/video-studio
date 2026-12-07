package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One entry of the conservative word list.
 *
 * [severity] is the canonical `blocking` or `soft` (legacy `bloqueante` /
 * `suave`). [term] is stored normalized for matching.
 */
@Serializable
data class WordEntry(
    val category: String,
    val severity: String,
    val term: String,
    val replacement: String,
)

/**
 * The conservative word list plus per-account single-word whitelists.
 */
@Serializable
data class WordList(
    val entries: List<WordEntry>,
    val whitelistByAccount: Map<String, List<String>> = emptyMap(),
)

/**
 * One risky-term finding of `script lint`.
 */
@Serializable
data class WordFinding(
    val slug: String,
    val account: String,
    val beat: String,
    val field: String,
    val category: String,
    val severity: String,
    val term: String,
    val replacement: String,
    val text: String,
)

/**
 * The `script lint` outcome for a set of scripts.
 */
@Serializable
data class WordLintReport(
    val findings: List<WordFinding>,
    val termCount: Int,
)
