package com.rotalex.videostudio.core.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Series(
    val account: String,
    val id: String,
    val name: String,
    val premise: String,
    val episodes: List<Episode> = emptyList(),
)

@Serializable
data class Episode(
    val id: String,
    val title: String,
    val angle: String? = null,
    val status: String = "planned",
    @SerialName("script_path") val scriptPath: String? = null,
    @SerialName("package_path") val packagePath: String? = null,
    @SerialName("suggested_style") val suggestedStyle: String? = null,
)
