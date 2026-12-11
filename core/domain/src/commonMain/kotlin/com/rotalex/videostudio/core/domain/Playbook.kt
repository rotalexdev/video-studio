package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One playbook gate finding.
 *
 * Rule ids (`P1-sin-playbook`, `P2-plantillas`) are the legacy machine
 * ids, kept stable for parity tooling.
 */
@Serializable
data class PlaybookFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * The playbook generation outcome: accounts covered, template types
 * emitted, whether the sheets were written to disk, and gate findings.
 */
@Serializable
data class PlaybookReport(
    val accounts: List<String>,
    val types: List<String>,
    val written: Boolean,
    val findings: List<PlaybookFinding> = emptyList(),
)
