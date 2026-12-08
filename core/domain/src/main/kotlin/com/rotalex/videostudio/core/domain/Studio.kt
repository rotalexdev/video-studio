package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One persisted studio project (`projects/<id>.json`, §14.2): the
 * editable document the web studio loads, saves, and eventually
 * sends to the render pipeline. Cues reuse the render cue shape so
 * a saved project is already render-compatible.
 */
@Serializable
data class StudioProject(
    val id: String,
    val name: String,
    val account: String,
    val cues: List<SceneCue> = emptyList(),
)

/**
 * The create-project request body: everything but the id, which the
 * server derives from the name.
 */
@Serializable
data class StudioProjectDraft(
    val name: String,
    val account: String,
    val cues: List<SceneCue> = emptyList(),
)
