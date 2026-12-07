package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class AudioBenchTest {
    private val voice = VoiceProfileLoader().loadBundled().first()

    private class FixedProvider(
        private val durationS: Double,
        private val failure: Boolean = false,
    ) : TtsPort {
        var calls = 0

        override suspend fun synthesize(req: TtsRequest): TtsResult {
            calls++
            if (failure) throw IllegalStateException("provider down")
            return TtsResult(
                provider = "fake",
                model = "model-x",
                seed = 0,
                sha256 = "0".repeat(64),
                durationS = durationS,
                audio = ByteArray(0),
            )
        }
    }

    private fun request() = TtsRequest(
        text = "uno dos tres cuatro cinco seis siete ocho nueve diez",
        voice = voice,
    )

    @Test
    fun `two runs report wall time, rtf, and upper medians`() {
        val ticks = listOf(0L, 1_000_000_000L, 1_000_000_000L, 3_000_000_000L).iterator()
        val bench = AudioBench(ticker = { ticks.next() })
        val provider = FixedProvider(durationS = 2.0)

        val report = runBlocking { bench.bench(provider, request(), runs = 2) }

        assertEquals("fake", report.provider)
        assertEquals(voice.id, report.voice)
        assertEquals(10, report.textWords)
        assertEquals(2, provider.calls)
        assertEquals(2, report.runs.size)
        assertEquals(1000L, report.runs[0].wallMs)
        assertEquals(0.5, report.runs[0].rtf)
        assertEquals(2000L, report.runs[1].wallMs)
        assertEquals(1.0, report.runs[1].rtf)
        assertEquals(1.0, report.medianRtf)
        assertEquals(2.0, report.medianDurationS)
    }

    @Test
    fun `single run median is the run itself`() {
        val ticks = listOf(5L, 500_000_005L).iterator()
        val bench = AudioBench(ticker = { ticks.next() })

        val report = runBlocking { bench.bench(FixedProvider(durationS = 4.0), request(), runs = 1) }

        assertEquals(500L, report.runs.single().wallMs)
        assertEquals(0.125, report.medianRtf)
        assertEquals(4.0, report.medianDurationS)
    }

    @Test
    fun `zero runs is rejected`() {
        val bench = AudioBench(ticker = { 0L })

        assertFailsWith<IllegalArgumentException> {
            runBlocking { bench.bench(FixedProvider(durationS = 1.0), request(), runs = 0) }
        }
    }

    @Test
    fun `provider failure propagates`() {
        val bench = AudioBench(ticker = { 0L })
        val provider = FixedProvider(durationS = 1.0, failure = true)

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { bench.bench(provider, request(), runs = 1) }
        }

        assertTrue(error.message!!.contains("provider down"), error.message)
    }
}
