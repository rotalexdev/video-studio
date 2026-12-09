package com.rotalex.videostudio.desktop

import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.shared.StudioState
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class DesktopSceneTest {

    private fun project(account: String) = StudioProject(
        id = "demo",
        name = "Demo",
        account = account,
        cues = listOf(
            SceneCue(
                beatId = "definicion",
                onScreen = "narrative/definition-card",
                onText = "EL 92",
                startFrame = 0,
                endFrame = 59,
            ),
        ),
    )

    @Test
    fun `scene maps project cues and bundled theme roles`() {
        val state = StudioState().load(project("riqueza_mental"))

        val scene = sceneFromState(state)

        assertEquals("demo", scene.slug)
        assertEquals("riqueza_mental", scene.account)
        assertEquals("riqueza_mental", scene.themeAccount)
        assertTrue(scene.themeRoles.isNotEmpty())
        assertEquals("definicion", scene.cues.single().beatId)
        assertEquals("EL 92", scene.cues.single().onText)
    }

    @Test
    fun `unknown account falls back to the first bundled theme`() {
        val state = StudioState().load(project("cuenta_inventada"))

        val scene = sceneFromState(state)

        assertEquals("estoico_diario", scene.themeAccount)
        assertTrue(scene.themeRoles.isNotEmpty())
    }

    @Test
    fun `empty state yields the quiet stage scene`() {
        val scene = sceneFromState(StudioState())

        assertTrue(scene.cues.isEmpty())
        assertEquals("", scene.slug)
    }
}
