package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One snapshot gate finding.
 *
 * Rule ids (`S0-sin-dir`, `S1-sin-snapshot`, `S2-roto`) are the legacy
 * machine ids, kept stable for parity tooling. [severity] is the
 * legacy `FAIL` or `AVISO`.
 */
@Serializable
data class SnapshotFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * One existing snapshot zip and its health verdict.
 */
@Serializable
data class SnapshotInfo(
    val name: String,
    val ok: Boolean,
    val detail: String,
    val sizeKb: Long,
)

/**
 * The snapshot gate outcome for a payload.
 */
@Serializable
data class SnapshotReport(
    val packages: Int,
    val snapshots: Int,
    val findings: List<SnapshotFinding>,
)
