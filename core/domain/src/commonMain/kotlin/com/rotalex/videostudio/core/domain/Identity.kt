package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One identity-consistency finding.
 *
 * Rule ids (`C1-cuenta-registrada`, `C2-voz-cuenta`,
 * `C3-poster-existe`, `C4-color-pack`, `C5-banda-unica`) are the
 * legacy machine ids, kept stable for parity tooling. [severity] is
 * the legacy `FAIL` or `AVISO`; [account] is `-` when the finding is
 * not tied to a registered account.
 */
@Serializable
data class IdentityFinding(
    val account: String,
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * The identity check outcome for a payload.
 */
@Serializable
data class IdentityReport(
    val findings: List<IdentityFinding>,
)
