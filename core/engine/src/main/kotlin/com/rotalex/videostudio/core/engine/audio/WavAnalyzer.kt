package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.WavStats
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

/**
 * PCM16 WAV waveform statistics, mirroring the legacy `wav_analizar()`:
 * stereo is mixed down truncating toward zero, levels are computed over
 * float samples normalized by 32768, and every reported value is rounded
 * exactly as the legacy rounds it.
 */
class WavAnalyzer {
    fun analyze(path: Path): WavStats = analyzeBytes(Files.readAllBytes(path))

    fun analyzeBytes(bytes: ByteArray): WavStats {
        require(bytes.size >= 12) { "Invalid WAV file" }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF") { "Invalid WAV file" }
        require(String(bytes, 8, 4, Charsets.US_ASCII) == "WAVE") { "Invalid WAV file" }

        var channels = 0
        var rate = 0
        var bitsPerSample = 0
        var dataOffset = -1
        var dataSize = 0
        var offset = 12
        while (offset + 8 <= bytes.size) {
            val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = buffer.getInt(offset + 4)
            when (chunkId) {
                "fmt " -> {
                    channels = buffer.getShort(offset + 10).toInt()
                    rate = buffer.getInt(offset + 12)
                    bitsPerSample = buffer.getShort(offset + 22).toInt()
                }
                "data" -> {
                    dataOffset = offset + 8
                    dataSize = chunkSize
                }
            }
            offset += 8 + chunkSize + (chunkSize % 2)
        }
        require(dataOffset >= 0 && rate > 0 && channels >= 1) { "Invalid WAV file" }
        val sampleWidth = bitsPerSample / 8
        require(sampleWidth == 2) { "sample width $sampleWidth != 2" }

        val frames = dataSize / (2 * channels)
        val samples = IntArray(frames)
        for (frame in 0 until frames) {
            var sum = 0
            for (channel in 0 until channels) {
                val index = dataOffset + (frame * channels + channel) * 2
                if (index + 1 < bytes.size) {
                    sum += buffer.getShort(index).toInt()
                }
            }
            samples[frame] = sum / channels
        }

        val values = DoubleArray(frames) { samples[it] / 32768.0 }
        val duration = frames.toDouble() / rate
        val peak = if (values.isEmpty()) 0.0 else values.maxOf { kotlin.math.abs(it) }
        val rms = if (values.isEmpty()) {
            0.0
        } else {
            sqrt(values.sumOf { it * it } / values.size)
        }
        val tailWindow = (rate * 120) / 1000
        val rmsFin = if (values.size > tailWindow && tailWindow > 0) {
            val tail = values.takeLast(tailWindow)
            sqrt(tail.sumOf { it * it } / tail.size)
        } else {
            rms
        }
        val silenceWindow = (rate * 300) / 1000
        val tailSamples = if (samples.size > silenceWindow && silenceWindow > 0) {
            samples.takeLast(silenceWindow)
        } else {
            samples.toList()
        }
        val tailSilence = if (tailSamples.isEmpty()) {
            1.0
        } else {
            tailSamples.count { kotlin.math.abs(it) < 200 }.toDouble() / tailSamples.size
        }

        return WavStats(
            durationS = roundTo(duration, 3),
            peak = roundTo(peak, 4),
            peakDbfs = roundTo(dbfs(peak), 1),
            rmsDbfs = roundTo(dbfs(rms), 1),
            rmsFinRatio = roundTo(rmsFin / max(rms, 1e-9), 3),
            tailSilencePct = roundTo(tailSilence * 100, 1),
            rate = rate,
            channels = channels,
        )
    }

    private fun dbfs(value: Double): Double {
        val bounded = max(value, 1e-9)
        return 20.0 * (ln(bounded) / ln(10.0))
    }

    private fun roundTo(value: Double, decimals: Int): Double {
        val factor = 10.0.pow(decimals)
        return round(value * factor) / factor
    }
}
