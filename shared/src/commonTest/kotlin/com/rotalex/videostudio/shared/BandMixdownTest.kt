package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.Band
import com.rotalex.videostudio.core.domain.SceneCue
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class BandMixdownTest {

    @Test
    fun threeStylesAreDeterministicDistinctAndNormalized() {
        val percusion = generateBandLoop(42, "percusion")
        val pad = generateBandLoop(42, "pad")
        val piano = generateBandLoop(42, "piano")

        assertContentEquals(percusion, generateBandLoop(42, "percusion"))
        assertFalse(percusion.contentEquals(pad))
        assertFalse(pad.contentEquals(piano))
        assertTrue(percusion.maxOf { abs(it.toInt()) } in 25_000..32_767)
        assertTrue(pad.maxOf { abs(it.toInt()) } in 25_000..32_767)
        assertTrue(piano.maxOf { abs(it.toInt()) } in 25_000..32_767)
    }

    @Test
    fun unknownStyleFallsBackToPad() {
        assertContentEquals(generateBandLoop(7, "pad"), generateBandLoop(7, "cumbia"))
        assertEquals(listOf("percusion", "pad", "piano"), BAND_STYLES)
    }

    @Test
    fun sfxKindsAndLengths() {
        assertEquals("impact", sfxKindForBeat("hook"))
        assertEquals("impact", sfxKindForBeat("hook-in"))
        assertEquals("impact", sfxKindForBeat("primer"))
        assertEquals("shimmer", sfxKindForBeat("cta"))
        assertEquals("shimmer", sfxKindForBeat("ultimo"))
        assertEquals("tick", sfxKindForBeat("dato"))

        assertEquals(14_400, generateSfx("impact").size) // 0.6s @24k
        assertEquals(12_000, generateSfx("shimmer").size) // 0.5s
        assertEquals(2_160, generateSfx("tick").size) // 0.09s
        assertContentEquals(generateSfx("impact"), generateSfx("impact"))
    }

    @Test
    fun mixdownDucksLoopUnderVoiceAndAddsSfx() {
        val voice = ShortArray(24_000) { i -> if (i < 12_000) 10_000 else 0 }
        val loop = generateBandLoop(1, "pad")
        val band = Band(gainDb = -6.0, duckDb = -12.0, sfxDb = -6.0)
        val events = listOf(0 to generateSfx("tick"))

        val mixed = mixBandWithVoice(voice, band, loop, events, sampleRate = 24_000)

        assertEquals(voice.size, mixed.size)
        // First half (voice present) must be quieter relative to
        // the voice-free second half once voice is subtracted:
        val duckedBand = (0 until 12_000).map { (mixed[it].toInt() - voice[it].toInt()).toDouble() }
        val freeBand = (12_000 until 24_000).map { mixed[it].toInt().toDouble() }
        val duckedRms = kotlin.math.sqrt(duckedBand.map { it * it }.average())
        val freeRms = kotlin.math.sqrt(freeBand.map { it * it }.average())
        assertTrue(duckedRms < freeRms * 0.6, "ducked=$duckedRms free=$freeRms")
    }

    @Test
    fun mixdownIsDeterministicAndBounded() {
        val voice = ShortArray(4_800) { 30_000 }
        val loop = generateBandLoop(3, "percusion")
        val band = Band()

        val a = mixBandWithVoice(voice, band, loop, emptyList(), sampleRate = 24_000)
        val b = mixBandWithVoice(voice, band, loop, emptyList(), sampleRate = 24_000)

        assertContentEquals(a, b)
        assertTrue(a.all { it in Short.MIN_VALUE..Short.MAX_VALUE })
    }

    @Test
    fun sfxTargetsResolveFirstLastAndPrefix() {
        val cues = listOf(
            SceneCue("hook", "text/keyword-pop", "H", emptyList(), 0, 29),
            SceneCue("dato-info", "text/keyword-pop", "D", emptyList(), 30, 89),
            SceneCue("cta-final", "host/follow-cta", "C", emptyList(), 90, 119),
        )

        val events = sfxEventsFor(cues, listOf("primer", "dato", "ultimo")) { frame -> frame * 800 }

        assertEquals(
            listOf(0 to "impact", 24_000 to "tick", 72_000 to "shimmer"),
            events,
        )
    }
}
