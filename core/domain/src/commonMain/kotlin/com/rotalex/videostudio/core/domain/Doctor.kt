package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One cross-reference finding of the legacy doctor (T34).
 *
 * Rule ids keep the legacy D1–D8 machine ids (for example `D1-ep-slug`,
 * `D4-bio-html`, `D8-manifest-guion`); details are English.
 */
@Serializable
data class DoctorFinding(
    val rule: String,
    val detail: String,
)

/**
 * The outcome of validating every cross-reference of a legacy payload.
 */
@Serializable
data class ReferenceDoctorReport(
    val findings: List<DoctorFinding>,
    val scripts: Int,
    val accounts: Int,
)
