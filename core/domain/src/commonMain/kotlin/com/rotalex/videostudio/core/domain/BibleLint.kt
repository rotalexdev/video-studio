package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One bible-lint check of a script.
 *
 * Check ids (`hook_sin_saludo`, `frases_prohibidas`, `vocab_evitado`,
 * `tuteo`, `frase_larga`, `promedio_alto`, `cta_debil`, `dato_sin_numero`,
 * `numero_sin_origen`, `beats`, `account`) are the legacy machine ids, kept
 * stable for parity tooling.
 */
@Serializable
data class BibleCheck(
    val check: String,
    val ok: Boolean,
    val detail: String,
)

/**
 * The bible-lint outcome for one script.
 */
@Serializable
data class BibleScriptReport(
    val slug: String,
    val account: String,
    val failures: List<String>,
    val checks: List<BibleCheck>,
)

/**
 * The bible-lint outcome for a set of scripts.
 */
@Serializable
data class BibleLintReport(
    val scripts: List<BibleScriptReport>,
)
