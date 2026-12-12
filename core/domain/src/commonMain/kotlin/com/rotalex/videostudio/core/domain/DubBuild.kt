package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * The outcome of assembling one dub script: output file, beat count,
 * target language, base sha256 and overflow warnings.
 */
@Serializable
data class DubBuildResult(
    val outputFile: String,
    val beats: Int,
    val language: String,
    val baseSha256: String,
    val warnings: List<String> = emptyList(),
)
