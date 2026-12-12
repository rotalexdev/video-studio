package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * The diff of one skill zip against its `skills/` directory.
 */
@Serializable
data class SkillDiff(
    val name: String,
    val onlyInZip: List<String> = emptyList(),
    val onlyInDir: List<String> = emptyList(),
    val different: List<String> = emptyList(),
    val identical: Int = 0,
) {
    val inSync: Boolean
        get() = onlyInZip.isEmpty() && onlyInDir.isEmpty() && different.isEmpty()
}

/**
 * The outcome of a skills sync check.
 */
@Serializable
data class SkillsReport(
    val diffs: List<SkillDiff>,
    val skipped: List<String> = emptyList(),
)

/**
 * The outcome of building the todo-en-uno bundle zip.
 */
@Serializable
data class BundleReport(
    val file: String,
    val entries: Int,
    val totalBytes: Long,
    val sections: Map<String, Int> = emptyMap(),
)
