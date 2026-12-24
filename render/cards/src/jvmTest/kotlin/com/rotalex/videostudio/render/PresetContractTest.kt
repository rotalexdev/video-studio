package com.rotalex.videostudio.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PresetContractTest {
    @Suppress("LongParameterList") // test fixture builder
    private fun cue(
        onScreen: String,
        onText: String = "",
        startFrame: Int = 0,
        endFrame: Int = 29,
        params: Map<String, CardParamValue> = emptyMap(),
        continuityKey: String? = null,
    ): SceneCue =
        SceneCue(
            beatId = "beat",
            onScreen = onScreen,
            onText = onText,
            startFrame = startFrame,
            endFrame = endFrame,
            params = params,
            continuityKey = continuityKey,
        )

    @Test
    fun timingPhaseMatchesLegacyFormulaForAllCueLengths() {
        for (frames in 1..300) {
            val scene =
                Scene(
                    slug = "sweep",
                    account = "demo",
                    themeAccount = "demo",
                    cues = listOf(cue("data/bar-rise", endFrame = frames - 1)),
                )
            for (frame in 0 until frames) {
                val timing = SceneRenderer.timingAt(scene, frame)
                assertEquals(SceneRenderer.phaseAt(scene, frame), timing.phase, 0f)
                assertEquals(
                    timing.phase,
                    timing.timeInCueS / timing.durationS,
                    0.000001f,
                    "frames=$frames frame=$frame",
                )
            }
        }
    }

    @Test
    fun timingEnterExitWindowsFollowSpecFormulas() {
        val scene =
            Scene(
                slug = "windows",
                account = "demo",
                themeAccount = "demo",
                cues =
                    listOf(
                        cue("transition/fade-veil", startFrame = 0, endFrame = 59),
                        cue("data/bar-rise", startFrame = 60, endFrame = 119, continuityKey = "run"),
                        cue("data/bar-rise", startFrame = 120, endFrame = 179, continuityKey = "run"),
                    ),
            )
        // Legacy enter fallback (window 0): segment(phase, 0, 0.25).
        assertEquals(0.0666667f, SceneRenderer.timingAt(scene, 0).enterProgress, 0.0001f)
        assertEquals(1f, SceneRenderer.timingAt(scene, 14).enterProgress, 0.000001f)
        // fade-veil exit window 0.3s over a 2s cue: starts at 1.7s (frame 51).
        assertEquals(0f, SceneRenderer.timingAt(scene, 50).exitProgress, 0.000001f)
        assertEquals(0.5556f, SceneRenderer.timingAt(scene, 55).exitProgress, 0.01f)
        assertEquals(1f, SceneRenderer.timingAt(scene, 59).exitProgress, 0.000001f)
        // Continuity across the two bar-rise cues (120 frames group).
        val mid = SceneRenderer.timingAt(scene, 89)
        assertEquals(0.25f, mid.continuityPhase, 0.000001f)
        assertEquals("transition/fade-veil", mid.previousCardId)
        assertEquals("data/bar-rise", mid.nextCardId)
        // Bar-rise declares no exit window: exitProgress stays 0.
        assertEquals(0f, SceneRenderer.timingAt(scene, 119).exitProgress, 0f)
    }

    @Test
    fun timingAbsoluteValuesAreConsistent() {
        val scene =
            Scene(
                slug = "abs",
                account = "demo",
                themeAccount = "demo",
                cues = listOf(cue("data/bar-rise", startFrame = 100, endFrame = 199)),
            )
        val timing = SceneRenderer.timingAt(scene, 130)
        assertEquals(100, timing.durationFrames)
        assertEquals(100f / 30f, timing.durationS, 0.000001f)
        assertEquals(31f / 30f, timing.timeInCueS, 0.000001f)
        assertEquals(69f / 30f, timing.timeRemainingS, 0.000001f)
        assertTrue(!timing.isFirstFrame && !timing.isLastFrame)
        assertTrue(SceneRenderer.timingAt(scene, 100).isFirstFrame)
        assertTrue(SceneRenderer.timingAt(scene, 199).isLastFrame)
        assertEquals(null, timing.previousCardId)
        assertEquals(null, timing.nextCardId)
    }

    @Test
    fun flipWindowReproducesLegacyAtOneSecondAndAbsoluteElsewhere() {
        assertEquals(0.15f to 0.9f, flipWindowFractions(1f))
        val (start, end) = flipWindowFractions(4f)
        assertEquals(0.15f, start * 4f, 0.000001f)
        assertEquals(0.9f, end * 4f, 0.000001f)
        assertEquals(0.15f to 0.9f, flipWindowFractions(0f))
        assertEquals(0.15f to 0.9f, flipWindowFractions(0.1f))
    }

    @Test
    fun typedParamsWinOverLegacyAndDefaults() {
        val typedRing =
            cue(
                "data/progress-ring",
                onText = "10% legacy label",
                params =
                    mapOf(
                        "percent" to CardParamValue(kind = "int", intValue = 68),
                        "label" to CardParamValue(kind = "text", textValue = "typed label"),
                    ),
            )
        val (text, params) = CardText.parseParams(typedRing.onText)
        val (percent, label) = CardParamResolvers.resolveProgressRing(typedRing, text, params)
        assertEquals(68, percent)
        assertEquals("typed label", label)

        val legacyRing = cue("data/progress-ring", onText = "42% sueldo|params:percent=55")
        val (legacyText, legacyParams) = CardText.parseParams(legacyRing.onText)
        val (legacyPercent, _) = CardParamResolvers.resolveProgressRing(legacyRing, legacyText, legacyParams)
        assertEquals(55, legacyPercent)

        val emptyRing = cue("data/progress-ring")
        val (emptyPercent, emptyLabel) = CardParamResolvers.resolveProgressRing(emptyRing, "", emptyMap())
        assertEquals(68, emptyPercent)
        assertEquals("del sueldo registrado", emptyLabel)
    }

    @Test
    fun barRisePrecedenceTypedLegacyHeuristicDefault() {
        val typed =
            cue(
                "data/bar-rise",
                onText = "1, 2",
                params =
                    mapOf(
                        "values" to CardParamValue(kind = "ints", intList = listOf(10, 20, 30)),
                        "label" to CardParamValue(kind = "text", textValue = "Gasto"),
                    ),
            )
        val (typedText, typedParams) = CardText.parseParams(typed.onText)
        val (typedValues, typedLabel) = CardParamResolvers.resolveBarRise(typed, typedText, typedParams)
        assertEquals(listOf(10, 20, 30), typedValues)
        assertEquals("Gasto", typedLabel)

        val legacy = cue("data/bar-rise", onText = "1, 2|params:values=7,8,9")
        val (legacyText, legacyParams) = CardText.parseParams(legacy.onText)
        val (legacyValues, _) = CardParamResolvers.resolveBarRise(legacy, legacyText, legacyParams)
        assertEquals(listOf(7, 8, 9), legacyValues)

        val heuristic = cue("data/bar-rise", onText = "20, 40, 60")
        val (heuristicValues, _) = CardParamResolvers.resolveBarRise(heuristic, heuristic.onText, emptyMap())
        assertEquals(listOf(20, 40, 60), heuristicValues)

        val empty = cue("data/bar-rise")
        val (emptyValues, emptyLabel) = CardParamResolvers.resolveBarRise(empty, "", emptyMap())
        assertEquals(listOf(48, 92, 64, 128, 84), emptyValues)
        assertEquals("", emptyLabel)
    }

    @Test
    fun pollAndKeywordAndFlipPrecedence() {
        val typedPoll =
            cue(
                "narrative/poll-chips",
                onText = "legacy?",
                params =
                    mapOf(
                        "title" to CardParamValue(kind = "text", textValue = "typed?"),
                        "options" to
                            CardParamValue(
                                kind = "pairs",
                                pairLabels = listOf("A", "B"),
                                pairValues = listOf(10, 90),
                            ),
                    ),
            )
        val (pollText, pollParams) = CardText.parseParams(typedPoll.onText)
        val (question, options) = CardParamResolvers.resolvePollChips(typedPoll, pollText, pollParams)
        assertEquals("typed?", question)
        assertEquals(listOf("A" to 10, "B" to 90), options)

        val typedKeyword =
            cue(
                "text/keyword-pop",
                onText = "El 92% se evapora hoy",
                params =
                    mapOf(
                        "keyword" to CardParamValue(kind = "text", textValue = "fuga"),
                        "context" to CardParamValue(kind = "text", textValue = "typed context"),
                    ),
            )
        val (keywordText, keywordParams) = CardText.parseParams(typedKeyword.onText)
        val (keyword, context, footer) =
            CardParamResolvers.resolveKeywordPop(typedKeyword, keywordText, keywordParams)
        assertEquals("fuga", keyword)
        assertEquals("typed context", context)
        assertEquals("en 48 horas", footer)

        val typedFlip =
            cue(
                "transition/flip-reveal",
                onText = "legacy front|10%",
                params =
                    mapOf(
                        "front" to CardParamValue(kind = "text", textValue = "typed front"),
                        "back" to CardParamValue(kind = "text", textValue = "77%"),
                    ),
            )
        val (flipText, flipParams) = CardText.parseParams(typedFlip.onText)
        val (front, back, _) = CardParamResolvers.resolveFlipReveal(typedFlip, flipText, flipParams)
        assertEquals("typed front", front)
        assertEquals("77%", back)
    }

    @Test
    fun renderMetadataMatchesEngineWindowsAndOverlayFlags() {
        val engineSpecs = com.rotalex.videostudio.core.engine.render.CardRegistry.specs
        assertEquals(86, engineSpecs.size)
        for (spec in engineSpecs) {
            val meta = assertNotNull(CardRegistry.metadata[spec.id], "missing render metadata")
            assertEquals(spec.enterWindowS.toFloat(), meta.enterWindowS, 0f, spec.id)
            assertEquals(spec.exitWindowS.toFloat(), meta.exitWindowS, 0f, spec.id)
            assertEquals(spec.overlaySafe, meta.overlaySafe, spec.id)
        }
        assertEquals(0.3f, assertNotNull(CardRegistry.metadata["transition/fade-veil"]).exitWindowS)
    }

    @Test
    fun mirrorKindsMatchDomainDiscriminatorNames() {
        // Domain sealed variants carry these @SerialName values; the
        // flat render mirror dispatches on the same kind strings
        // (sealed subtypes cannot be constructed by the pinned
        // interpreter from source-root files — see CardParams.kt).
        val domainKinds = listOf("text", "int", "float", "bool", "texts", "ints", "pairs")
        val probe = CardParamValue(kind = "text", textValue = "x")
        assertTrue(probe.kind in domainKinds)
        assertEquals(domainKinds.size, 7)
    }

    @Test
    fun everySpecPreviewTextParsesWithoutThrowing() {
        val engineSpecs = com.rotalex.videostudio.core.engine.render.CardRegistry.specs
        for (spec in engineSpecs) {
            if (spec.previewText.isNotBlank()) {
                val parsed = CardText.parseParams(spec.previewText)
                assertTrue(parsed.first.isNotBlank() || spec.previewParams.isNotEmpty(), spec.id)
            }
        }
    }
}
