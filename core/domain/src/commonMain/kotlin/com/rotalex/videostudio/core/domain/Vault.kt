package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One vault finding.
 *
 * Rule ids (`B1-manual-parse`, `B1-manual-lista`, `B2-entrada`,
 * `B3-reuso-exacto`, `B4-reutilizado`, `B5-lectura`, `B6-reuso-similar`)
 * are the legacy machine ids, kept stable for parity tooling.
 * [severity] is the legacy `FAIL` or `AVISO`.
 */
@Serializable
data class VaultFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * One recorded source of a vault piece.
 */
@Serializable
data class VaultSource(
    val slug: String,
    val origin: String,
)

/**
 * One validated-material vault piece: a hook, CTA or claim text with
 * every source that used it.
 */
@Serializable
data class VaultItem(
    val account: String,
    val type: String,
    val text: String,
    val sources: List<VaultSource> = emptyList(),
    val allowReuse: Boolean = false,
)

/**
 * The vault build outcome: pieces, reused count and findings.
 */
@Serializable
data class VaultReport(
    val pieces: Int,
    val reused: Int,
    val findings: List<VaultFinding>,
)
