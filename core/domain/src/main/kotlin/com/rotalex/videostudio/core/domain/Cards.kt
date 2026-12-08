package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One card specification of the render card registry.
 *
 * [textSlots] names the on-screen text slots the card consumes; an
 * empty list means the card renders without text.
 */
@Serializable
data class CardSpec(
    val id: String,
    val category: String,
    val textSlots: List<String> = emptyList(),
    val minDurationS: Double = 0.0,
    val maxDurationS: Double? = null,
)

/**
 * One scene cue: the card (and stack) shown for a beat's frame range.
 */
@Serializable
data class SceneCue(
    val beatId: String,
    val onScreen: String?,
    val onText: String,
    val stack: List<String> = emptyList(),
    val startFrame: Int,
    val endFrame: Int,
)

/**
 * The embedded render input of one script: identity, account, theme,
 * and cues per beat frame range.
 */
@Serializable
data class Scene(
    val slug: String,
    val account: String,
    val themeAccount: String,
    val cues: List<SceneCue>,
    val themeRoles: Map<String, String> = emptyMap(),
)

/**
 * The pure resolution of one frame against a [Scene]: which beat and
 * card are on screen at that frame, or no beat/card outside every cue.
 */
@Serializable
data class RenderedFrame(
    val frameIndex: Int,
    val beatId: String?,
    val cardId: String?,
    val onText: String,
    val stack: List<String> = emptyList(),
)
