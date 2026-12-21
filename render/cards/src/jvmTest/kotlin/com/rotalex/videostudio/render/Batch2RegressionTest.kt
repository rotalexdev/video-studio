package com.rotalex.videostudio.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Fix-batch regressions (§2 legacy text keys, §3 seconds springs,
 * §5 stagger validation). Legacy-key cases go through the same
 * resolver precedence the dispatch inlines; the dispatch twin of
 * each case is proven by the CI interpreter smoke render.
 */
class Batch2RegressionTest {
    private val tolerance: Float = 0.0001f

    private fun cue(
        onScreen: String,
        onText: String = "",
        params: Map<String, CardParamValue> = emptyMap(),
    ): SceneCue =
        SceneCue(
            beatId = "beat",
            onScreen = onScreen,
            onText = onText,
            startFrame = 0,
            endFrame = 29,
            params = params,
        )

    @Test
    fun legacyLabelKeyWorksOnBarRiseAndProgressRing() {
        val bar =
            cue("data/bar-rise", onText = "20, 40|params:label=Gasto semanal")
        val (barText, barParams) = CardText.parseParams(bar.onText)
        assertEquals("Gasto semanal", CardParamResolvers.resolveBarRise(bar, barText, barParams).second)

        val ring =
            cue("data/progress-ring", onText = "42% sueldo|params:label=Legacy label")
        val (ringText, ringParams) = CardText.parseParams(ring.onText)
        assertEquals("Legacy label", CardParamResolvers.resolveProgressRing(ring, ringText, ringParams).second)
    }

    @Test
    fun legacyTitleKeyWorksOnPollChips() {
        val poll = cue("narrative/poll-chips", onText = "Legacy Q?|params:title=Where does it go?")
        val (pollText, pollParams) = CardText.parseParams(poll.onText)
        assertEquals("Where does it go?", CardParamResolvers.resolvePollChips(poll, pollText, pollParams).first)
    }

    @Test
    fun legacyKeywordContextKeysWorkOnKeywordPop() {
        val keyword =
            cue(
                "text/keyword-pop",
                onText = "El 92% se evapora hoy|params:keyword=fuga;context=Legacy context",
            )
        val (text, params) = CardText.parseParams(keyword.onText)
        val (resolvedKeyword, context, _) = CardParamResolvers.resolveKeywordPop(keyword, text, params)
        assertEquals("fuga", resolvedKeyword)
        assertEquals("Legacy context", context)
    }

    @Test
    fun legacyBackKeyWorksOnFlipReveal() {
        val flip = cue("transition/flip-reveal", onText = "front words here|params:back=55%")
        val (text, params) = CardText.parseParams(flip.onText)
        assertEquals("55%", CardParamResolvers.resolveFlipReveal(flip, text, params).second)
    }

    @Test
    fun typedTextParamsWinOverLegacyTextKeys() {
        val ring =
            cue(
                "data/progress-ring",
                onText = "42% sueldo|params:label=Legacy label",
                params = mapOf("label" to CardParamValue(kind = "text", textValue = "Typed label")),
            )
        val (text, params) = CardText.parseParams(ring.onText)
        assertEquals("Typed label", CardParamResolvers.resolveProgressRing(ring, text, params).second)

        val flip =
            cue(
                "transition/flip-reveal",
                onText = "front words here|params:back=55%",
                params = mapOf("back" to CardParamValue(kind = "text", textValue = "77%")),
            )
        val (flipText, flipParams) = CardText.parseParams(flip.onText)
        assertEquals("77%", CardParamResolvers.resolveFlipReveal(flip, flipText, flipParams).second)
    }

    @Test
    fun secondsSpringMorphReachesToByWindowEnd() {
        val timeline = timeline(track("m", 0f, 1f, 0f, 0.1f, CurveKind.SPRING_MORPH))
        // Independently computed: springAt(t, 14, 0.85) / springAt(0.1, 14, 0.85).
        assertEquals(0.112918f, timeline.sample(timingAt(0.025f)).progress("m"), tolerance)
        assertEquals(0.370374f, timeline.sample(timingAt(0.05f)).progress("m"), tolerance)
        assertEquals(0.684023f, timeline.sample(timingAt(0.075f)).progress("m"), tolerance)
        assertEquals(1f, timeline.sample(timingAt(0.1f)).progress("m"), tolerance)
        assertEquals(1f, timeline.sample(timingAt(0.2f)).progress("m"), tolerance)
        assertEquals(1f, timeline.sample(timingAt(0.2f))["m"], tolerance)
    }

    @Test
    fun secondsSpringSettleReachesToByWindowEnd() {
        val timeline = timeline(track("s", 0f, 100f, 0f, 0.5f, CurveKind.SPRING_SETTLE))
        // Independently computed: springAt(t, 6, 1.0) / springAt(0.5, 6, 1.0).
        assertEquals(21.6468f, timeline.sample(timingAt(0.125f))["s"], tolerance)
        assertEquals(55.213f, timeline.sample(timingAt(0.25f))["s"], tolerance)
        assertEquals(100f, timeline.sample(timingAt(0.5f))["s"], tolerance)
        assertEquals(100f, timeline.sample(timingAt(1f))["s"], tolerance)
    }

    @Test
    fun staggerTracksWithNonPositiveCountThrowsWithPrefix() {
        val zero =
            assertFailsWith<IllegalArgumentException> {
                staggerTracks("bar", 0, 0f, 1f, 0f, 1f, span = 1f)
            }
        assertTrue(zero.message.orEmpty().contains("bar"), zero.message)
        val negative =
            assertFailsWith<IllegalArgumentException> {
                staggerTracks("bar", -2, 0f, 1f, 0f, 1f, span = 1f)
            }
        assertTrue(negative.message.orEmpty().contains("bar"), negative.message)
    }

    private fun timingAt(seconds: Float): CueTiming {
        val fps = 1000
        return CueTiming(
            phase = 0f,
            frameIndex = (seconds * fps).toInt() - 1,
            cueStartFrame = 0,
            cueEndFrame = 100000,
            fps = fps,
            enterProgress = 0f,
            exitProgress = 0f,
            continuityPhase = 0f,
            previousCardId = null,
            nextCardId = null,
        )
    }
}
