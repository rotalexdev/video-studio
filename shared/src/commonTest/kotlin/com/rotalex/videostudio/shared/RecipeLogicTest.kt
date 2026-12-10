package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.Recipe
import com.rotalex.videostudio.core.domain.Retiming
import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.Stacking
import com.rotalex.videostudio.core.domain.StudioProject
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class RecipeLogicTest {

    private fun cue(beatId: String, start: Int, end: Int) = SceneCue(
        beatId = beatId,
        onScreen = "text/keyword-pop",
        onText = beatId,
        startFrame = start,
        endFrame = end,
    )

    private val cues = listOf(
        cue("hook", 0, 29),
        cue("dato", 30, 89),
        cue("cta", 90, 119),
    )

    private val recipe = Recipe(
        name = "riqueza_mental",
        retiming = Retiming(gapS = 0.5, hookPlusS = 0.6, ctaPlusS = 0.9),
        stacking = listOf(Stacking(target = "dato", card = "host/follow-cta")),
    )

    @Test
    fun applyRecipeRetimesWithGapHookAndCtaRipple() {
        val out = applyRecipeFrames(cues, recipe)

        // hook: 30f + 0.6s*30=18 -> 0..47; gap 15 -> dato 63..122 (60f)
        // gap 15 -> cta 138..194 (30f + 0.9s*30=27 -> 57f)
        assertEquals(listOf(0, 63, 138), out.map { it.startFrame })
        assertEquals(listOf(47, 122, 194), out.map { it.endFrame })
        assertEquals(listOf("host/follow-cta"), out[1].stack)
        assertEquals(emptyList(), out[0].stack)
    }

    @Test
    fun applyRecipeWildcardStacksAllAndDedupes() {
        val gilt = recipe.copy(
            stacking = listOf(
                Stacking(target = "*", card = "text/kicker"),
                Stacking(target = "dato", card = "text/kicker"),
            ),
        )

        val out = applyRecipeFrames(cues, gilt)

        assertEquals(listOf("text/kicker"), out[0].stack)
        assertEquals(listOf("text/kicker"), out[1].stack)
        assertEquals(listOf("text/kicker"), out[2].stack)
    }

    @Test
    fun recipeForAccountMatchesById() {
        val recipes = listOf(recipe)

        assertEquals(recipe, recipeForAccount("riqueza_mental", recipes))
        assertNull(recipeForAccount("", recipes))
        assertNull(recipeForAccount("unknown", recipes))
        assertNull(recipeForAccount(null, recipes))
    }

    @Test
    fun applyRecipeIsOneUndoableEditAndSetsThemeAccount() {
        val project = StudioProject(
            id = "demo",
            name = "Demo",
            account = "riqueza_mental",
            cues = cues,
        )
        val loaded = StudioState().load(project)
        assertEquals("riqueza_mental", loaded.themeAccount)

        val applied = loaded.applyRecipe(recipe)
        assertEquals(1, applied.undoStack.size)
        assertEquals(138, applied.project?.cues?.get(2)?.startFrame)
        assertTrue(applied.dirty)

        val undone = applied.undo()
        assertEquals(90, undone.project?.cues?.get(2)?.startFrame)
    }

    @Test
    fun setThemeAccountIsUndoableAndLoadResetsIt() {
        val project = StudioProject(
            id = "demo",
            name = "Demo",
            account = "riqueza_mental",
            cues = cues,
        )
        val themed = StudioState().load(project).setThemeAccount("estoico_diario")

        assertEquals("estoico_diario", themed.themeAccount)
        assertTrue(themed.dirty)

        val reloaded = themed.load(project)
        assertEquals("riqueza_mental", reloaded.themeAccount)
        assertTrue(reloaded.undoStack.isEmpty())
    }
}
