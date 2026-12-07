package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * One open finding of the board.
 *
 * Rules keep the legacy ids (`T-abierto-<tool>`, `T-nuevo-<tool>`,
 * `T-series-parse`); severity is the legacy `FAIL` for blockers.
 */
@Serializable
data class BoardFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * Matrix block: cuentas, scripts, and current packages by file hash.
 */
@Serializable
data class MatrixData(
    val accounts: Int,
    val scripts: Int,
    val current: List<String>,
    val withoutPackage: List<String>,
)

/**
 * One series block entry: derived state per episode.
 */
@Serializable
data class SeriesBoardEntry(
    val account: String,
    val name: String?,
    val episodes: List<String>,
)

/**
 * Vault block counts.
 */
@Serializable
data class VaultData(
    val pieces: Int,
    val reused: Int,
)

/**
 * Radar block: latest snapshot file and its idea count.
 */
@Serializable
data class RadarData(
    val snapshot: String,
    val ideas: Int,
)

/**
 * The 9-block board aggregate.
 *
 * Optional blocks are `null` when their source report never ran, exactly
 * like the legacy board omitting them. [brollWithoutCue] is the legacy
 * b-roll report `pendientes` value passed through untouched.
 * [openFailures] is the per-tool open-FAIL summary and is present only
 * when at least one tool has open failures.
 */
@Serializable
data class BoardReport(
    val matrix: MatrixData,
    val series: List<SeriesBoardEntry>,
    val data: Map<String, Int>? = null,
    val vault: VaultData? = null,
    val radar: RadarData? = null,
    val protection: Map<String, Int>,
    val brollWithoutCue: JsonElement? = null,
    val metricsRows: Int,
    val newLayer: Map<String, Int>,
    val openFailures: Map<String, Int>? = null,
    val findings: List<BoardFinding>,
)
