package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One tool of the operations manual inventory: a CLI leaf command
 * with its capability id (legacy `T-NN`, empty for infrastructure
 * tools), one-line title/summary, long flags and gate support.
 */
@Serializable
data class ManualTool(
    val name: String,
    val tid: String = "",
    val title: String = "",
    val summary: String = "",
    val flags: List<String> = emptyList(),
    val hasGate: Boolean = false,
)

/**
 * One manual-consistency finding.
 *
 * Rule ids (`M1-sin-gate`, `M2-sin-docstring`) are the legacy machine
 * ids, kept stable for parity tooling.
 */
@Serializable
data class ManualFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * Aggregate counts of a manual run.
 */
@Serializable
data class ManualSummary(
    val tools: Int,
    val withGate: Int,
    val fails: Int,
    val warnings: Int,
)

/**
 * The operations-manual outcome: structured inventory plus findings.
 */
@Serializable
data class ManualReport(
    val summary: ManualSummary,
    val tools: List<ManualTool>,
    val findings: List<ManualFinding>,
)
