package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.CardParamValue
import com.rotalex.videostudio.core.domain.ParamType
import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardRegistryTest {
    @Test
    fun `registry carries the 90 cards across eight categories`() {
        assertEquals(90, CardRegistry.specs.size)
        assertEquals(
            90,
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
        assertEquals(90, CardRegistry.specs.size)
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

    @Test
    fun flowFieldSpecDeclaresBoundedTypedParams() {
        val spec =
            CardRegistry.find("bg/flow-field") ?: throw AssertionError("missing bg/flow-field spec")
        assertEquals("bg", spec.category)
        assertEquals(listOf("seed", "density", "scale", "speed"), spec.params.map { it.name })
        assertEquals(ParamType.INT, spec.params[0].type)
        assertEquals(ParamType.INT, spec.params[1].type)
        assertEquals(ParamType.FLOAT, spec.params[2].type)
        assertEquals(ParamType.FLOAT, spec.params[3].type)
        assertEquals(0.0, spec.params[1].min)
        assertEquals(100.0, spec.params[1].max)
        assertEquals(0.25, spec.params[2].min)
        assertEquals(4.0, spec.params[2].max)
        assertEquals(0.1, spec.params[3].min)
        assertEquals(3.0, spec.params[3].max)
        assertTrue(!spec.overlaySafe, "bg/flow-field is an opaque background, not overlay-safe")
        assertEquals(setOf("seed", "density", "scale", "speed"), spec.previewParams.keys)
    }

    @Test
    fun flowFieldValidationRejectsOutOfRangeTypedParams() {
        fun flowCue(params: Map<String, CardParamValue>): SceneCue =
            cue(onScreen = "bg/flow-field", onText = "", frames = 0..89, cardParams = params)

        val overDensity = errorsOf(flowCue(mapOf("density" to CardParamValue.IntValue(501))))
        assertTrue(overDensity.any { it.message.contains("density") }, "$overDensity")
        val density101 = errorsOf(flowCue(mapOf("density" to CardParamValue.IntValue(101))))
        assertTrue(density101.any { it.message.contains("density") }, "$density101")
        val density100 = errorsOf(flowCue(mapOf("density" to CardParamValue.IntValue(100))))
        assertTrue(density100.isEmpty(), "$density100")
        val overScale = errorsOf(flowCue(mapOf("scale" to CardParamValue.FloatValue(9f))))
        assertTrue(overScale.any { it.message.contains("scale") }, "$overScale")
        val underSpeed = errorsOf(flowCue(mapOf("speed" to CardParamValue.FloatValue(-1f))))
        assertTrue(underSpeed.any { it.message.contains("speed") }, "$underSpeed")
        val wrongSeedType = errorsOf(flowCue(mapOf("seed" to CardParamValue.Text("x"))))
        assertTrue(wrongSeedType.any { it.message.contains("seed") }, "$wrongSeedType")
        val valid =
            errorsOf(
                flowCue(
                    mapOf(
                        "seed" to CardParamValue.IntValue(7),
                        "density" to CardParamValue.IntValue(72),
                        "scale" to CardParamValue.FloatValue(1.6f),
                        "speed" to CardParamValue.FloatValue(1f),
                    ),
                ),
            )
        assertTrue(valid.isEmpty(), "$valid")
    }

    @Test
    fun liquidWavesSpecDeclaresBoundedTypedParams() {
        val spec =
            CardRegistry.find("bg/liquid-waves") ?: throw AssertionError("missing bg/liquid-waves spec")
        assertEquals("bg", spec.category)
        assertEquals(listOf("seed", "level", "layers", "speed", "amplitude"), spec.params.map { it.name })
        assertEquals(ParamType.INT, spec.params[0].type)
        assertEquals(ParamType.FLOAT, spec.params[1].type)
        assertEquals(ParamType.INT, spec.params[2].type)
        assertEquals(0.0, spec.params[1].min)
        assertEquals(1.0, spec.params[1].max)
        assertEquals(1.0, spec.params[2].min)
        assertEquals(4.0, spec.params[2].max)
        assertEquals(0.15, spec.params[4].max)
        assertTrue(!spec.overlaySafe, "bg/liquid-waves is an opaque background, not overlay-safe")
        assertEquals(setOf("seed", "level", "layers", "speed", "amplitude"), spec.previewParams.keys)
    }

    @Test
    fun liquidWavesValidationEdges() {
        fun liquidCue(params: Map<String, CardParamValue>): SceneCue =
            cue(onScreen = "bg/liquid-waves", onText = "", frames = 0..89, cardParams = params)

        val levelOver = errorsOf(liquidCue(mapOf("level" to CardParamValue.FloatValue(1.01f))))
        assertTrue(levelOver.any { it.message.contains("level") }, "$levelOver")
        val levelEdge = errorsOf(liquidCue(mapOf("level" to CardParamValue.FloatValue(1f))))
        assertTrue(levelEdge.isEmpty(), "$levelEdge")
        val layersOver = errorsOf(liquidCue(mapOf("layers" to CardParamValue.IntValue(5))))
        assertTrue(layersOver.any { it.message.contains("layers") }, "$layersOver")
        val layersEdge = errorsOf(liquidCue(mapOf("layers" to CardParamValue.IntValue(4))))
        assertTrue(layersEdge.isEmpty(), "$layersEdge")
        val amplitudeUnder = errorsOf(liquidCue(mapOf("amplitude" to CardParamValue.FloatValue(-0.1f))))
        assertTrue(amplitudeUnder.any { it.message.contains("amplitude") }, "$amplitudeUnder")
    }

    @Test
    fun parallaxMotesSpecDeclaresBoundedTypedParams() {
        val spec =
            CardRegistry.find("bg/parallax-motes") ?: throw AssertionError("missing bg/parallax-motes spec")
        assertEquals("bg", spec.category)
        assertEquals(listOf("seed", "layers", "motes", "drift", "speed"), spec.params.map { it.name })
        assertEquals(ParamType.INT, spec.params[2].type)
        assertEquals(0.0, spec.params[2].min)
        assertEquals(100.0, spec.params[2].max)
        assertEquals(1.0, spec.params[1].min)
        assertEquals(4.0, spec.params[1].max)
        assertEquals(2.0, spec.params[3].max)
        assertTrue(!spec.overlaySafe, "bg/parallax-motes is an opaque background, not overlay-safe")
        assertEquals(setOf("seed", "layers", "motes", "drift", "speed"), spec.previewParams.keys)
    }

    @Test
    fun parallaxMotesValidationEdges() {
        fun parallaxCue(params: Map<String, CardParamValue>): SceneCue =
            cue(onScreen = "bg/parallax-motes", onText = "", frames = 0..89, cardParams = params)

        val motesOver = errorsOf(parallaxCue(mapOf("motes" to CardParamValue.IntValue(101))))
        assertTrue(motesOver.any { it.message.contains("motes") }, "$motesOver")
        val motesEdge = errorsOf(parallaxCue(mapOf("motes" to CardParamValue.IntValue(100))))
        assertTrue(motesEdge.isEmpty(), "$motesEdge")
        val driftOver = errorsOf(parallaxCue(mapOf("drift" to CardParamValue.FloatValue(2.1f))))
        assertTrue(driftOver.any { it.message.contains("drift") }, "$driftOver")
        val driftEdge = errorsOf(parallaxCue(mapOf("drift" to CardParamValue.FloatValue(2f))))
        assertTrue(driftEdge.isEmpty(), "$driftEdge")
        val layersOver = errorsOf(parallaxCue(mapOf("layers" to CardParamValue.IntValue(5))))
        assertTrue(layersOver.any { it.message.contains("layers") }, "$layersOver")
    }

    @Test
    fun generativePatternSpecDeclaresBoundedTypedParams() {
        val spec =
            CardRegistry.find("bg/generative-pattern")
                ?: throw AssertionError("missing bg/generative-pattern spec")
        assertEquals("bg", spec.category)
        assertEquals(listOf("seed", "mode", "density", "speed", "steps"), spec.params.map { it.name })
        assertEquals(ParamType.TEXT, spec.params[1].type)
        assertEquals(listOf("moire", "grid", "halftone"), spec.params[1].allowedValues)
        assertEquals(0.0, spec.params[2].min)
        assertEquals(40.0, spec.params[2].max)
        assertEquals(1.0, spec.params[4].min)
        assertEquals(24.0, spec.params[4].max)
        assertTrue(!spec.overlaySafe, "bg/generative-pattern is an opaque background, not overlay-safe")
        assertEquals(setOf("seed", "mode", "density", "speed", "steps"), spec.previewParams.keys)
    }

    @Test
    fun generativePatternValidationEdges() {
        fun generativeCue(params: Map<String, CardParamValue>): SceneCue =
            cue(onScreen = "bg/generative-pattern", onText = "", frames = 0..89, cardParams = params)

        val badMode = errorsOf(generativeCue(mapOf("mode" to CardParamValue.Text("bogus"))))
        assertTrue(badMode.any { it.message.contains("mode") }, "$badMode")
        val goodMode = errorsOf(generativeCue(mapOf("mode" to CardParamValue.Text("halftone"))))
        assertTrue(goodMode.isEmpty(), "$goodMode")
        val densityOver = errorsOf(generativeCue(mapOf("density" to CardParamValue.IntValue(41))))
        assertTrue(densityOver.any { it.message.contains("density") }, "$densityOver")
        val densityEdge = errorsOf(generativeCue(mapOf("density" to CardParamValue.IntValue(40))))
        assertTrue(densityEdge.isEmpty(), "$densityEdge")
        val stepsOver = errorsOf(generativeCue(mapOf("steps" to CardParamValue.IntValue(25))))
        assertTrue(stepsOver.any { it.message.contains("steps") }, "$stepsOver")
        val stepsEdge = errorsOf(generativeCue(mapOf("steps" to CardParamValue.IntValue(24))))
        assertTrue(stepsEdge.isEmpty(), "$stepsEdge")
        val negativeSeed = errorsOf(generativeCue(mapOf("seed" to CardParamValue.IntValue(-1))))
        assertTrue(negativeSeed.any { it.message.contains("seed") }, "$negativeSeed")
    }

    @Test
    fun metaballsSpecDeclaresBoundedTypedParams() {
        val spec =
            CardRegistry.find("bg/metaballs") ?: throw AssertionError("missing bg/metaballs spec")
        assertEquals("bg", spec.category)
        assertEquals(listOf("seed", "balls", "radius", "speed", "threshold"), spec.params.map { it.name })
        assertEquals(ParamType.INT, spec.params[1].type)
        assertEquals(0.0, spec.params[1].min)
        assertEquals(8.0, spec.params[1].max)
        assertEquals(0.35, spec.params[2].max)
        assertEquals(0.05, spec.params[4].min)
        assertEquals(2.5, spec.params[4].max)
        assertTrue(!spec.overlaySafe, "bg/metaballs is an opaque background, not overlay-safe")
        assertEquals(setOf("seed", "balls", "radius", "speed", "threshold"), spec.previewParams.keys)
    }

    @Test
    fun metaballsValidationEdges() {
        fun metaballsCue(params: Map<String, CardParamValue>): SceneCue =
            cue(onScreen = "bg/metaballs", onText = "", frames = 0..89, cardParams = params)

        val ballsOver = errorsOf(metaballsCue(mapOf("balls" to CardParamValue.IntValue(9))))
        assertTrue(ballsOver.any { it.message.contains("balls") }, "$ballsOver")
        val ballsEdge = errorsOf(metaballsCue(mapOf("balls" to CardParamValue.IntValue(8))))
        assertTrue(ballsEdge.isEmpty(), "$ballsEdge")
        val radiusOver = errorsOf(metaballsCue(mapOf("radius" to CardParamValue.FloatValue(0.36f))))
        assertTrue(radiusOver.any { it.message.contains("radius") }, "$radiusOver")
        val thresholdUnder = errorsOf(metaballsCue(mapOf("threshold" to CardParamValue.FloatValue(0.01f))))
        assertTrue(thresholdUnder.any { it.message.contains("threshold") }, "$thresholdUnder")
        val thresholdEdge = errorsOf(metaballsCue(mapOf("threshold" to CardParamValue.FloatValue(2.5f))))
        assertTrue(thresholdEdge.isEmpty(), "$thresholdEdge")
    }
}
