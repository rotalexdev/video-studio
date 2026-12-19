package com.rotalex.videostudio.render

/**
 * The scene shapes generated chunk sources construct and the
 * renderer consumes. These mirror the domain `Scene`/`SceneCue`
 * (engine validation/planning keeps using the domain types); they
 * are real classes here — not typealiases — so generated sources
 * rendered by the fast-compose binary resolve them from the cards
 * sources alone via `--source-root`.
 */
data class SceneCue(
    val beatId: String,
    val onScreen: String?,
    val onText: String,
    val stack: List<String> = emptyList(),
    val startFrame: Int,
    val endFrame: Int,
    val params: Map<String, CardParamValue> = emptyMap(),
    val continuityKey: String? = null,
)

data class Scene(
    val slug: String,
    val account: String,
    val themeAccount: String,
    val cues: List<SceneCue>,
    val themeRoles: Map<String, String> = emptyMap(),
    val fps: Int = 30,
)
