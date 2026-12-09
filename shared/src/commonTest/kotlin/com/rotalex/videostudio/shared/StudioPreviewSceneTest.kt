package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.core.domain.ThemeMeta
import com.rotalex.videostudio.core.domain.ThemeTokens
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class StudioPreviewSceneTest {

    private val tokens = ThemeTokens(
        meta = ThemeMeta(account = "riqueza_mental", seed = "#112233", variant = "neutral"),
        light = mapOf("primary" to "#111111", "surface" to "#FFFFFF"),
        dark = mapOf(
            "surface" to "#000000",
            "on-surface" to "#FFFFFF",
            "primary" to "#EEEEEE",
        ),
    )

    private fun project(account: String) = StudioProject(
        id = "demo",
        name = "Demo",
        account = account,
        cues = listOf(
            SceneCue(
                beatId = "definicion",
                onScreen = "narrative/definition-card",
                onText = "EL 92",
                stack = listOf("text/kicker"),
                startFrame = 0,
                endFrame = 59,
            ),
        ),
    )

    @Test
    fun paletteRolesFromTokensUsesDarkSchemeInCanonicalOrder() {
        val roles = paletteRolesFromTokens(tokens)

        assertEquals(listOf("surface", "on-surface", "primary"), roles.keys.toList())
        assertEquals("#000000", roles["surface"])
        assertEquals("#EEEEEE", roles["primary"])
    }

    @Test
    fun themeAccountForFallsBackToFirstBundled() {
        val bundled = listOf("estoico_diario", "riqueza_mental")

        assertEquals("riqueza_mental", themeAccountFor("riqueza_mental", bundled))
        assertEquals("estoico_diario", themeAccountFor("unknown", bundled))
        assertEquals("estoico_diario", themeAccountFor(null, bundled))
    }

    @Test
    fun sceneFromStateMapsProjectToRenderScene() {
        val state = StudioState().load(project("riqueza_mental"))

        val scene = sceneFromState(
            state = state,
            themeAccount = "riqueza_mental",
            themeRoles = mapOf("surface" to "#000000"),
        )

        assertEquals("demo", scene.slug)
        assertEquals("riqueza_mental", scene.account)
        assertEquals("riqueza_mental", scene.themeAccount)
        assertEquals(mapOf("surface" to "#000000"), scene.themeRoles)
        val cue = scene.cues.single()
        assertEquals("definicion", cue.beatId)
        assertEquals("EL 92", cue.onText)
        assertEquals(listOf("text/kicker"), cue.stack)
        assertTrue(cue.startFrame == 0 && cue.endFrame == 59)
    }
}
