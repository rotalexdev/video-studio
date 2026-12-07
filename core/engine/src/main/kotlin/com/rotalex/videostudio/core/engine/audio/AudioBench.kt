package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.BenchReport
import com.rotalex.videostudio.core.domain.BenchRun
import com.rotalex.videostudio.core.domain.TtsRequest

/**
 * Benchmarks a [TtsPort] directly (no cache): the same request is
 * synthesized N times, each timed with an injectable ticker, and the
 * report aggregates upper medians of duration and RTF.
 */
class AudioBench(
    private val ticker: () -> Long = { System.nanoTime() },
) {
    suspend fun bench(provider: TtsPort, req: TtsRequest, runs: Int): BenchReport {
        require(runs >= 1) { "runs must be at least 1" }
        val results = mutableListOf<BenchRun>()
        var providerName = ""
        repeat(runs) { index ->
            val start = ticker()
            val result = provider.synthesize(req)
            val wallMs = (ticker() - start) / 1_000_000
            providerName = result.provider
            val rtf = if (result.durationS > 0) (wallMs / 1000.0) / result.durationS else 0.0
            results += BenchRun(
                run = index + 1,
                durationS = result.durationS,
                wallMs = wallMs,
                rtf = rtf,
            )
        }
        return BenchReport(
            provider = providerName,
            voice = req.voice.id,
            textWords = wordCount(req.text),
            runs = results,
            medianRtf = median(results.map { it.rtf }),
            medianDurationS = median(results.map { it.durationS }),
        )
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private fun wordCount(text: String): Int =
        text.trim().split(WHITESPACE).filter { it.isNotEmpty() }.size

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}
