package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.CardParamValue
import com.rotalex.videostudio.core.domain.LabelValue
import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue
import org.junit.jupiter.api.Test
import kotlin.test.assertTrue

/**
 * Fix-batch §5 validation: a required TEXT param present but
 * empty is an ERROR (no silent fallback to heuristics), and
 * poll-chips pair values are range-checked as percentages.
 */
class ValidationFixesTest {
    private fun sceneWith(cue: SceneCue): Scene =
        Scene(
            slug = "fixes",
            account = "riqueza_mental",
            themeAccount = "riqueza_mental",
            cues = listOf(cue),
        )

    @Test
    fun `required text param present but empty fails validation`() {
        val cue =
            SceneCue(
                beatId = "kw",
                onScreen = "text/keyword-pop",
                onText = "El 92% se evapora hoy",
                startFrame = 0,
                endFrame = 29,
                cardParams = mapOf("keyword" to CardParamValue.Text("")),
            )
        val errors = CardRegistry.validateSceneStructured(sceneWith(cue)).filter { it.severity == Severity.ERROR }
        assertTrue(errors.any { it.message.contains("keyword") && it.message.contains("empty") }, "$errors")
    }

    @Test
    fun `poll pair values outside percentage range fail validation`() {
        val cue =
            SceneCue(
                beatId = "poll",
                onScreen = "narrative/poll-chips",
                onText = "¿A dónde?",
                startFrame = 0,
                endFrame = 29,
                cardParams =
                    mapOf(
                        "options" to
                            CardParamValue.Pairs(
                                listOf(LabelValue("A", 150), LabelValue("B", -5)),
                            ),
                    ),
            )
        val errors = CardRegistry.validateSceneStructured(sceneWith(cue)).filter { it.severity == Severity.ERROR }
        assertTrue(errors.any { it.message.contains("options") }, "$errors")
    }

    @Test
    fun `poll pair values at percentage bounds pass validation`() {
        val cue =
            SceneCue(
                beatId = "poll",
                onScreen = "narrative/poll-chips",
                onText = "¿A dónde?",
                startFrame = 0,
                endFrame = 29,
                cardParams =
                    mapOf(
                        "options" to
                            CardParamValue.Pairs(
                                listOf(LabelValue("A", 0), LabelValue("B", 100)),
                            ),
                    ),
            )
        val errors = CardRegistry.validateSceneStructured(sceneWith(cue)).filter { it.severity == Severity.ERROR }
        assertTrue(errors.none { it.message.contains("options") }, "$errors")
    }
}
