package com.rotalex.videostudio.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardTextAnimTest {
    @Test
    fun firstPercentExtractsBoundedPercentsOnly() {
        assertEquals(45, CardText.firstPercent("sube 45% hoy"))
        assertEquals(0, CardText.firstPercent("0%"))
        assertEquals(100, CardText.firstPercent("100%"))
        assertNull(CardText.firstPercent("120%"))
        assertNull(CardText.firstPercent("sin numero"))
        assertEquals("45%", CardText.firstPercentToken("sube 45% hoy"))
        assertEquals("45 %", CardText.firstPercentToken("sube 45 % hoy"))
    }

    @Test
    fun numberTokensTrimTrailingPunctuation() {
        assertEquals(listOf("1.200", "35%"), CardText.numberTokens("Hay 1.200 visitas y 35% mas."))
        assertEquals(emptyList(), CardText.numberTokens("sin numeros"))
        assertEquals(listOf("7"), CardText.numberTokens("paso 7."))
    }

    @Test
    fun pipePartsTrimAndDropEmpties() {
        assertEquals(listOf("a", "b", "c"), CardText.pipeParts(" a | b || c "))
        assertEquals(listOf("solo"), CardText.pipeParts("solo"))
        assertTrue(CardText.pipeParts(" | ").isEmpty())
    }

    @Test
    fun longestWordStripsEdgePunctuation() {
        assertEquals("Guarda", CardText.longestWord("¡Guarda esto ahora!"))
        assertEquals("", CardText.longestWord(""))
        assertEquals("esto", CardText.longestWord("...esto."))
    }

    @Test
    fun stripTokenCollapsesWhitespace() {
        assertEquals("hola mundo", CardText.stripToken("hola 45% mundo", "45%"))
        assertEquals("hola mundo", CardText.stripToken("hola   mundo", "missing"))
        assertEquals("hola mundo", CardText.stripToken("hola   mundo", ""))
    }

    @Test
    fun sentencePartsPreferPipesThenSplitOneDot() {
        assertEquals(listOf("a", "b", "c"), CardText.sentenceParts("a|b|c"))
        assertEquals(listOf("Uno.", "Dos"), CardText.sentenceParts("Uno. Dos"))
        assertEquals(listOf("Hola."), CardText.sentenceParts("Hola."))
        assertEquals(listOf("sin punto"), CardText.sentenceParts("sin punto"))
        assertTrue(CardText.sentenceParts("   ").isEmpty())
    }

    @Test
    fun splitPairSplitsOnFirstColon() {
        assertEquals("clave" to "valor", CardText.splitPair("clave: valor"))
        assertEquals("a" to "b:c", CardText.splitPair("a:b:c"))
        assertEquals("solo" to "", CardText.splitPair(" solo "))
    }

    @Test
    fun parseParamsSplitsTrailingSegmentAndDropsInvalidPairs() {
        assertEquals(
            "Texto" to mapOf("color" to "rojo", "size" to "2"),
            CardText.parseParams("Texto|params:color=rojo;size=2"),
        )
        assertEquals("plano" to emptyMap(), CardText.parseParams("plano"))
        assertEquals("T" to mapOf("ok" to "1"), CardText.parseParams("T|params:sinigual;=vacio;ok=1"))
        assertEquals("A|params:x=1" to mapOf("y" to "2"), CardText.parseParams("A|params:x=1|params:y=2"))
    }

    @Test
    fun animClampsAndEases() {
        assertEquals(0f, Anim.clamp01(-1f))
        assertEquals(1f, Anim.clamp01(2f))
        assertEquals(0.5f, Anim.clamp01(0.5f))
        assertEquals(0f, Anim.easeOutCubic(0f))
        assertEquals(1f, Anim.easeOutCubic(1f))
        assertEquals(0.875f, Anim.easeOutCubic(0.5f), 1e-6f)
        assertEquals(0f, Anim.easeOutCubic(-3f))
    }

    @Test
    fun animSegmentsHandleRangesAndDegenerateRanges() {
        assertEquals(0f, Anim.segment(0.1f, 0.2f, 0.8f))
        assertEquals(1f, Anim.segment(0.9f, 0.2f, 0.8f))
        assertEquals(0.5f, Anim.segment(0.5f, 0.2f, 0.8f), 1e-6f)
        assertEquals(1f, Anim.segment(0.8f, 0.5f, 0.5f))
        assertEquals(0f, Anim.segment(0.4f, 0.5f, 0.5f))
        assertEquals(0.875f, Anim.eased(0.5f, 0f, 1f), 1e-6f)
    }

    @Test
    fun animateCountCountsGroupsAndKeepsSuffix() {
        assertEquals("100%", CountAnimator.animateCount("100%", 1f))
        assertEquals("0%", CountAnimator.animateCount("100%", 0f))
        assertEquals("1.200", CountAnimator.animateCount("1.200", 1f))
        assertEquals("43", CountAnimator.animateCount("50", 0.4f))
        assertEquals("abc", CountAnimator.animateCount("abc", 0.5f))
    }

    @Test
    fun flipAngleTurnsFrontToBackAcrossTheWindow() {
        assertEquals(0f, Anim.flipAngle(0f, 0.15f, 0.85f), 1e-6f)
        assertEquals(180f, Anim.flipAngle(1f, 0.15f, 0.85f), 1e-6f)
        assertEquals(157.5f, Anim.flipAngle(0.5f, 0f, 1f), 1e-4f)
        assertEquals(true, Anim.flipAngle(0.1f, 0f, 1f) < 90f)
    }

    @Test
    fun facingFrontSwapsAtNinetyDegrees() {
        assertEquals(true, Anim.facingFront(0f))
        assertEquals(true, Anim.facingFront(90f))
        assertEquals(false, Anim.facingFront(91f))
        assertEquals(false, Anim.facingFront(180f))
        assertEquals(false, Anim.facingFront(269f))
        assertEquals(true, Anim.facingFront(270f))
        assertEquals(true, Anim.facingFront(-10f))
        assertEquals(true, Anim.facingFront(450f))
    }

    @Test
    fun easingRolesMatchTheirContracts() {
        assertEquals(0f, Anim.easeInCubic(0f), 1e-6f)
        assertEquals(1f, Anim.easeInCubic(1f), 1e-6f)
        assertEquals(0.125f, Anim.easeInCubic(0.5f), 1e-6f)
        assertEquals(0.0625f, Anim.easeInOutCubic(0.25f), 1e-6f)
        assertEquals(0.5f, Anim.easeInOutCubic(0.5f), 1e-6f)
        assertEquals(0.9375f, Anim.easeInOutCubic(0.75f), 1e-6f)
        assertEquals(0f, Anim.easeOutBack(0f), 1e-6f)
        assertEquals(1f, Anim.easeOutBack(1f), 1e-6f)
        assertEquals(1.0877f, Anim.easeOutBack(0.5f), 1e-3f)
        assertTrue(Anim.easeOutBack(0.7f) < 1.1f)
        assertTrue(Anim.easeOutBack(0.5f) > 1f)
    }

    @Test
    fun staggeredGroupStartsTogetherAndEndsTogether() {
        assertEquals(0f, Anim.staggered(0f, 0, 4), 1e-6f)
        assertEquals(0f, Anim.staggered(0f, 3, 4), 1e-6f)
        assertEquals(1f, Anim.staggered(1f, 0, 4), 1e-6f)
        assertEquals(1f, Anim.staggered(1f, 3, 4), 1e-6f)
        assertTrue(Anim.staggered(0.5f, 0, 4) > Anim.staggered(0.5f, 3, 4))
        assertEquals(1f, Anim.staggered(1f, 0, 1), 1e-6f)
    }
}
