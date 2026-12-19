package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.CardParamValue
import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class CardRegistryTest {
    @Test
    fun `registry carries the 85 cards across eight categories`() {
        assertEquals(85, CardRegistry.specs.size)
        assertEquals(
            85,
            CardRegistry.specs
                .map { it.id }
                .toSet()
                .size,
        )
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
        cues: List<SceneCue> =
            listOf(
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
    ): Scene =
        Scene(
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
        val errors =
            CardRegistry.validateScene(
                scene(
                    cues =
                        listOf(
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
        val errors =
            CardRegistry.validateScene(
                scene(
                    cues =
                        listOf(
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

    private fun cue(
        onScreen: String,
        onText: String = "92% del sueldo",
        frames: IntRange = 0..74,
        cardParams: Map<String, CardParamValue> = emptyMap(),
    ): SceneCue =
        SceneCue(
            beatId = "beat",
            onScreen = onScreen,
            onText = onText,
            stack = emptyList(),
            startFrame = frames.first,
            endFrame = frames.last,
            cardParams = cardParams,
        )

    private fun errorsOf(cue: SceneCue): List<ValidationIssue> =
        CardRegistry.validateCueStructured(cue).filter { it.severity == Severity.ERROR }

    private fun warningsOf(cue: SceneCue): List<ValidationIssue> =
        CardRegistry.validateCueStructured(cue).filter { it.severity == Severity.WARNING }

    @Test
    fun `every spec carries description suggested duration and preview`() {
        assertEquals(85, CardRegistry.specs.size)
        for (spec in CardRegistry.specs) {
            assertTrue(spec.description.isNotBlank(), spec.id)
            assertTrue(
                spec.suggestedDurationS in 1.5..4.0,
                "${spec.id} suggested ${spec.suggestedDurationS}",
            )
            if (spec.textSlots.isNotEmpty()) {
                assertTrue(spec.previewText.isNotBlank(), spec.id)
            }
        }
        assertEquals(14, CardRegistry.specs.count { it.overlaySafe })
        assertEquals(0.3, CardRegistry.find("transition/fade-veil")?.exitWindowS ?: -1.0, 1e-9)
        for (id in listOf(
            "data/progress-ring",
            "data/bar-rise",
            "narrative/poll-chips",
            "text/keyword-pop",
            "transition/flip-reveal",
        )) {
            assertTrue(CardRegistry.find(id)?.params?.isNotEmpty() == true, id)
        }
    }

    @Test
    fun `unknown typed param on schema card is an error`() {
        val found =
            errorsOf(
                cue("data/progress-ring", cardParams = mapOf("bogus" to CardParamValue.IntValue(1))),
            )
        assertTrue(found.any { it.message.contains("bogus") }, "$found")
    }

    @Test
    fun `wrong typed param type is an error`() {
        val found =
            errorsOf(
                cue("data/progress-ring", cardParams = mapOf("percent" to CardParamValue.Text("x"))),
            )
        assertTrue(found.any { it.message.contains("percent") && it.message.contains("expected INT") }, "$found")
    }

    @Test
    fun `out of range typed values are errors`() {
        val percent =
            errorsOf(
                cue("data/progress-ring", cardParams = mapOf("percent" to CardParamValue.IntValue(101))),
            )
        assertTrue(percent.any { it.message.contains("percent") }, "$percent")

        val count =
            errorsOf(
                cue(
                    "data/bar-rise",
                    cardParams = mapOf("values" to CardParamValue.IntList(listOf(1, 2, 3, 4, 5, 6))),
                ),
            )
        assertTrue(count.any { it.message.contains("values") && it.message.contains("items") }, "$count")

        val item =
            errorsOf(
                cue(
                    "data/bar-rise",
                    cardParams = mapOf("values" to CardParamValue.IntList(listOf(10, 2000))),
                ),
            )
        assertTrue(item.any { it.message.contains("item 2000") }, "$item")
    }

    @Test
    fun `missing required typed param fails only when typed params are used`() {
        val withTypedOnly =
            errorsOf(
                cue(
                    "text/keyword-pop",
                    onText = "",
                    cardParams = mapOf("context" to CardParamValue.Text("ctx")),
                ),
            )
        assertTrue(withTypedOnly.any { it.message.contains("keyword") }, "$withTypedOnly")

        val legacyOnly = errorsOf(cue("text/keyword-pop", onText = "hola mundo"))
        assertTrue(legacyOnly.isEmpty(), "$legacyOnly")
    }

    @Test
    fun `unknown legacy param key warns but never errors`() {
        val schemaCardWarned =
            warningsOf(
                cue("text/keyword-pop", onText = "hola mundo|params:boguskey=1"),
            )
        assertTrue(schemaCardWarned.any { it.message.contains("boguskey") }, "$schemaCardWarned")
        assertTrue(errorsOf(cue("text/keyword-pop", onText = "hola mundo|params:boguskey=1")).isEmpty())

        val schemaLessWarned =
            warningsOf(
                cue("bg/quiet-stage", onText = "x|params:zzz=1"),
            )
        assertTrue(schemaLessWarned.any { it.message.contains("zzz") }, "$schemaLessWarned")
    }

    @Test
    fun `typed params on schema-less card warn as ignored`() {
        val warned =
            warningsOf(
                cue("bg/quiet-stage", onText = "", cardParams = mapOf("x" to CardParamValue.IntValue(1))),
            )
        assertTrue(warned.any { it.message.contains("schema-less") }, "$warned")
    }

    @Test
    fun `duration bounds error and suggestion distance warns`() {
        val shortScene =
            Scene(
                slug = "short",
                account = "demo",
                themeAccount = "demo",
                cues = listOf(cue("data/progress-ring", frames = 0..14)),
            )
        val shortIssues = CardRegistry.validateSceneStructured(shortScene)
        assertTrue(
            shortIssues.any { it.severity == Severity.ERROR && it.message.contains("below minimum") },
            "$shortIssues",
        )

        val tinyScene =
            Scene(
                slug = "tiny",
                account = "demo",
                themeAccount = "demo",
                cues = listOf(cue("narrative/definition-card", onText = "X", frames = 0..2)),
            )
        val tinyIssues = CardRegistry.validateSceneStructured(tinyScene)
        assertTrue(
            tinyIssues.any { it.severity == Severity.WARNING && it.message.contains("suggested") },
            "$tinyIssues",
        )
        assertTrue(tinyIssues.none { it.severity == Severity.ERROR }, "$tinyIssues")
    }

    @Test
    fun `non overlay-safe stack entry warns instead of failing`() {
        val warned =
            warningsOf(
                cue("narrative/definition-card").copy(stack = listOf("data/bar-rise")),
            )
        assertTrue(warned.any { it.message.contains("not overlay-safe") }, "$warned")
        val quietStack =
            warningsOf(
                cue("narrative/definition-card").copy(stack = listOf("emphasis/hand-circle")),
            )
        assertTrue(quietStack.none { it.message.contains("overlay-safe") }, "$quietStack")
    }
}
