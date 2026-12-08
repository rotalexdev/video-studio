package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class CardRegistryTest {
    @Test
    fun `registry carries the 35 legacy cards across eight categories`() {
        assertEquals(35, CardRegistry.specs.size)
        assertEquals(35, CardRegistry.specs.map { it.id }.toSet().size)
        assertEquals(
            setOf("bg", "camera", "data", "emphasis", "host", "narrative", "text", "transition"),
            CardRegistry.specs.map { it.category }.toSet(),
        )
        assertEquals("text", CardRegistry.find("text/impact-open")?.category)
        assertEquals("data", CardRegistry.find("data/stat-card")?.category)
        assertEquals("host", CardRegistry.find("host/follow-cta")?.category)
        assertNull(CardRegistry.find("nope/nope"))
    }

    private fun scene(
        cues: List<SceneCue> = listOf(
            SceneCue(
                beatId = "definicion",
                onScreen = "narrative/definition-card",
                onText = "EL 92",
                startFrame = 0,
                endFrame = 74,
            ),
            SceneCue(
                beatId = "porque",
                onScreen = "text/keyword-pop",
                onText = "NO ES CAPACIDAD",
                stack = listOf("emphasis/hand-circle"),
                startFrame = 75,
                endFrame = 119,
            ),
        ),
    ): Scene = Scene(
        slug = "concept-drop-mental",
        account = "riqueza_mental",
        themeAccount = "riqueza_mental",
        cues = cues,
    )

    @Test
    fun `valid scene has no validation errors`() {
        assertTrue(CardRegistry.validateScene(scene()).isEmpty())
    }

    @Test
    fun `unknown cards and stack entries are reported per beat`() {
        val errors = CardRegistry.validateScene(
            scene(
                cues = listOf(
                    SceneCue(
                        beatId = "porque",
                        onScreen = "text/bogus-card",
                        onText = "X",
                        stack = listOf("emphasis/bogus-stack"),
                        startFrame = 75,
                        endFrame = 119,
                    ),
                ),
            ),
        )

        assertEquals(2, errors.size)
        assertTrue(errors.any { it.contains("porque") && it.contains("text/bogus-card") }, "$errors")
        assertTrue(errors.any { it.contains("emphasis/bogus-stack") }, "$errors")
    }

    @Test
    fun `missing on-screen and required text are reported`() {
        val errors = CardRegistry.validateScene(
            scene(
                cues = listOf(
                    SceneCue(
                        beatId = "hook",
                        onScreen = null,
                        onText = "",
                        startFrame = 0,
                        endFrame = 10,
                    ),
                    SceneCue(
                        beatId = "cta",
                        onScreen = "host/follow-cta",
                        onText = " ",
                        startFrame = 11,
                        endFrame = 20,
                    ),
                ),
            ),
        )

        assertEquals(2, errors.size)
        assertTrue(errors.any { it.contains("hook") }, "$errors")
        assertTrue(errors.any { it.contains("cta") }, "$errors")
    }

    @Test
    fun `renderer resolves the cue containing the frame`() {
        val renderer = SimpleSceneRenderer

        val hook = renderer.renderFrame(scene(), frameIndex = 0)
        assertEquals("definicion", hook.beatId)
        assertEquals("narrative/definition-card", hook.cardId)
        assertEquals("EL 92", hook.onText)

        val porque = renderer.renderFrame(scene(), frameIndex = 80)
        assertEquals("porque", porque.beatId)
        assertEquals("text/keyword-pop", porque.cardId)
        assertEquals(listOf("emphasis/hand-circle"), porque.stack)

        val outside = renderer.renderFrame(scene(), frameIndex = 500)
        assertNull(outside.beatId)
        assertNull(outside.cardId)
        assertEquals("", outside.onText)
    }
}
