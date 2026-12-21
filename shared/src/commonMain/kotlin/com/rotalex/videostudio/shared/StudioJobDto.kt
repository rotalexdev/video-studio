package com.rotalex.videostudio.shared

import kotlinx.serialization.Serializable

/**
 * Wire mirror of the server `StudioJob` record
 * (`jobs/<id>/job.json`), defined here because `:shared` must
 * not depend on the server module types. Field-for-field the
 * same JSON shape `GET /api/jobs/{id}` returns; defaults match
 * the server record so legacy payloads decode unchanged.
 */
@Serializable
data class StudioJobDto(
    val id: String,
    val slug: String,
    val status: String,
    val progress: Double = 0.0,
    val message: String = "",
    val artifacts: List<String> = emptyList(),
    val error: String? = null,
    val script: String? = null,
    val narration: String? = null,
    val draft: Boolean = false,
    val themeAccount: String? = null,
    val chunkSize: Int? = null,
    val density: Int? = null,
    val target: String = "local",
    val createdAt: Long = 0,
) {
    val terminal: Boolean
        get() = status == STATUS_DONE || status == STATUS_FAILED || status == STATUS_CANCELLED

    companion object {
        const val STATUS_QUEUED = "queued"
        const val STATUS_RUNNING = "running"
        const val STATUS_DONE = "done"
        const val STATUS_FAILED = "failed"
        const val STATUS_CANCELLED = "cancelled"
    }
}
