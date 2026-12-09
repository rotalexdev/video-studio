package com.rotalex.videostudio.desktop

import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.core.engine.render.ThemeTokensLoader
import com.rotalex.videostudio.shared.StudioState
import com.rotalex.videostudio.shared.sceneFromState
import com.rotalex.videostudio.shared.themeAccountFor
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

    private fun sceneFor(account: String): com.rotalex.videostudio.render.Scene {
        val bundled = ThemeTokensLoader.bundledAccounts()
        val themeAccount = themeAccountFor(account, bundled)
        val roles = ThemeTokensLoader.paletteRoles(ThemeTokensLoader().loadBundled(themeAccount))
        return sceneFromState(StudioState().load(project(account)), themeAccount, roles)
    }

    @Test
    fun `scene maps project cues and bundled theme roles`() {
        val scene = sceneFor("riqueza_mental")

        assertEquals("demo", scene.slug)
        assertEquals("riqueza_mental", scene.account)
        assertEquals("riqueza_mental", scene.themeAccount)
        assertTrue(scene.themeRoles.isNotEmpty())
        assertEquals("definicion", scene.cues.single().beatId)
        assertEquals("EL 92", scene.cues.single().onText)
    }

    @Test
    fun `unknown account falls back to the first bundled theme`() {
        val scene = sceneFor("cuenta_inventada")

        assertEquals("estoico_diario", scene.themeAccount)
        assertTrue(scene.themeRoles.isNotEmpty())
    }

    @Test
    fun `empty state yields the quiet stage scene`() {
        val bundled = ThemeTokensLoader.bundledAccounts()
        val themeAccount = themeAccountFor(null, bundled)
        val roles = ThemeTokensLoader.paletteRoles(ThemeTokensLoader().loadBundled(themeAccount))

        val scene = sceneFromState(StudioState(), themeAccount, roles)

        assertTrue(scene.cues.isEmpty())
        assertEquals("", scene.slug)
    }
}
