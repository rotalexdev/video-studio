package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One installed model file expected under the models root, with the
 * SHA-256 hex digest its bytes must match.
 */
@Serializable
data class ModelInstallFile(
    val path: String,
    val sha256: String,
)

/**
 * Caller-supplied verification spec for a model install:
 * `{"files":[{"path":"<relative>","sha256":"<hex>"}]}`.
 */
@Serializable
data class ModelInstallSpec(
    val files: List<ModelInstallFile> = emptyList(),
)

/**
 * The outcome of a model install.
 */
@Serializable
data class ModelInstallOutcome(
    val packageId: String,
    val modelsRoot: String,
    val verifiedFiles: Int,
    val files: List<String>,
)
