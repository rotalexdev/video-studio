package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * The files of a publish kit package.
 */
@Serializable
data class PublishFiles(
    val video: String,
    val covers: List<String>,
    val captionsSrt: String,
)

/**
 * One platform entry of a publish kit.
 */
@Serializable
data class PublishPlatform(
    val caption: String? = null,
    val schedule: String,
    val charLimit: Int? = null,
    val titleCharLimit: Int? = null,
)

/**
 * The per-platform publication plan.
 */
@Serializable
data class PublishPlatforms(
    val tiktok: PublishPlatform,
    val instagramReels: PublishPlatform,
    val youtubeShorts: PublishPlatform,
)

/**
 * The publish kit metadata: deterministic, timestamp-free, and keyed
 * by the SHA-256 of the script it was built from.
 */
@Serializable
data class PublishKit(
    val version: Int = 1,
    val slug: String,
    val scriptSha256: String,
    val account: String,
    val style: String,
    val topic: String,
    val durationS: Double,
    val files: PublishFiles,
    val platforms: PublishPlatforms,
    val hashtags: List<String>,
    val captionTone: String,
    val checklist: List<String>,
)
