package com.rotalex.videostudio.render

import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SceneRendererPhaseTest {

    private fun scene(onScreen: String? = "text/impact-open"): Scene = Scene(
        slug = "s",
        account = "demo",
        themeAccount = "demo",
        cues = listOf(
            SceneCue(
                beatId = "b1",
                onScreen = onScreen,
                onText = "hola",
                stack = listOf("host/lower-third"),
                startFrame = 10,
                endFrame = 19,
            ),
        ),
    )

    @Test
    fun phaseIsCueLocalAndInclusiveAtBothEdges() {
        val scene = scene()

        assertEquals(0.1f, SceneRenderer.phaseAt(scene, 10), 1e-6f)
        assertEquals(0.5f, SceneRenderer.phaseAt(scene, 14), 1e-6f)
        assertEquals(1f, SceneRenderer.phaseAt(scene, 19), 1e-6f)
        assertEquals(0f, SceneRenderer.phaseAt(scene, 9))
        assertEquals(0f, SceneRenderer.phaseAt(scene, 20))
        assertEquals(0f, SceneRenderer.phaseAt(scene, -1))
    }

    @Test
    fun phaseIsZeroWithoutMainCardEvenInsideCue() {
        assertEquals(0f, SceneRenderer.phaseAt(scene(onScreen = null), 14))
        assertTrue(SceneRenderer.layers(scene(onScreen = null), 14).isEmpty())
    }

    @Test
    fun layersIncludeEdgeFramesAndCopyStackWithoutNestedStack() {
        val scene = scene()

        val first = SceneRenderer.layers(scene, 10)
        val last = SceneRenderer.layers(scene, 19)

        assertEquals(listOf("text/impact-open", "host/lower-third"), first.map { it.onScreen })
        assertEquals(first.map { it.onScreen }, last.map { it.onScreen })
        assertTrue(first.drop(1).all { it.stack.isEmpty() && it.startFrame == 10 && it.endFrame == 19 })
        assertTrue(SceneRenderer.layers(scene, 20).isEmpty())
    }

    @Test
    fun emptySceneHasNoLayersAndZeroPhase() {
        val scene = Scene(slug = "s", account = "demo", themeAccount = "demo", cues = emptyList())

        assertTrue(SceneRenderer.layers(scene, 0).isEmpty())
        assertEquals(0f, SceneRenderer.phaseAt(scene, 0))
    }
}
