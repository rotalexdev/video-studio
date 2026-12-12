package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One media-kit finding. Rule id `M1-sin-bio` is the legacy machine
 * id, kept stable for parity tooling.
 */
@Serializable
data class MediaKitFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * The media-kit outcome: generated PDF file names and findings.
 */
@Serializable
data class MediaKitReport(
    val pdfs: List<String> = emptyList(),
    val findings: List<MediaKitFinding> = emptyList(),
)
