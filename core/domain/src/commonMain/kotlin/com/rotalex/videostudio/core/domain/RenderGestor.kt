package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One render-gestor finding. Rule ids (`G1-render-roto`,
 * `G2-render-stale`, `G3-sin-render`) are the legacy machine ids,
 * kept stable for parity tooling.
 */
@Serializable
data class RenderGestorFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * The render state of one package: `CURRENT` (QA ok, frames ==
 * timeline, script sha current), `STALE`, `NO_RENDER` or `BROKEN`.
 */
@Serializable
data class RenderPackageState(
    val slug: String,
    val state: String,
    val detail: String,
    val scriptCurrent: Boolean = false,
)

/**
 * The render-gestor outcome over the packages of a payload.
 */
@Serializable
data class RenderGestorReport(
    val packages: Int,
    val current: Int,
    val states: List<RenderPackageState> = emptyList(),
    val findings: List<RenderGestorFinding> = emptyList(),
)
