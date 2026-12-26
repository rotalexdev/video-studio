package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.PI
import kotlin.math.sin

/** One versioned bench fixture: a deterministic script of a declared duration. */
data class BenchFixture(
    val id: String,
    val durationS: Double,
    val script: Script,
) {
    /** Planned frames at the fixed 30 fps plan rate. */
    val frames: Int = (durationS * BenchFixtures.FPS).toInt()
}

/**
 * Deterministic bench fixtures (strict-engine Phase 2): W5/W15/
 * W45 scripts tiling [0, duration] in 2 s beats, so beat
 * transitions land on frames 60/120/180/240... — crossing every
 * chunk boundary of the protocol matrix (60/120/240). The first
 * beat pair shares a `continuityKey` across the 60-frame
 * boundary and even beats carry a one-card `stack`. No TTS, no
 * network: narration is a synthetic exact-duration WAV written
 * by [writeExactWav].
 */
object BenchFixtures {
    const val FPS: Int = 30
    const val SAMPLE_RATE: Int = 24_000

    fun fixture(id: String): BenchFixture =
        when (id) {
            "W5" -> build("W5", W5_DURATION_S)
            "W15" -> build("W15", W15_DURATION_S)
            "W45" -> build("W45", W45_DURATION_S)
            else -> throw IllegalArgumentException("Unknown bench fixture: $id (expected W5, W15 or W45)")
        }

    fun all(): List<BenchFixture> = listOf(fixture("W5"), fixture("W15"), fixture("W45"))

    /** Canonical fixture hash: sha256 of the script's stable JSON encoding. */
    fun hash(fixture: BenchFixture): String {
        val canonical =
            Json {
                encodeDefaults = true
                prettyPrint = false
            }.encodeToString(fixture.script)
        return sha256Hex(canonical.encodeToByteArray())
    }

    /** Writes a mono PCM16 sine WAV of exactly [durationS] seconds. */
    fun writeExactWav(
        path: Path,
        durationS: Double,
    ) {
        val samples = (durationS * SAMPLE_RATE).toInt()
        val dataSize = samples * 2
        val buffer = ByteBuffer.allocate(WAV_HEADER_BYTES + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".encodeToByteArray())
        buffer.putInt(RIFF_CHUNK_MARGIN + dataSize)
        buffer.put("WAVE".encodeToByteArray())
        buffer.put("fmt ".encodeToByteArray())
        buffer.putInt(FMT_CHUNK_SIZE)
        buffer.putShort(1)
        buffer.putShort(1)
        buffer.putInt(SAMPLE_RATE)
        buffer.putInt(SAMPLE_RATE * 2)
        buffer.putShort(BYTES_PER_SAMPLE)
        buffer.putShort(BITS_PER_SAMPLE)
        buffer.put("data".encodeToByteArray())
        buffer.putInt(dataSize)
        for (index in 0 until samples) {
            val value = (AMPLITUDE * sin(2.0 * PI * TONE_HZ * index / SAMPLE_RATE)).toInt()
            buffer.putShort(value.toShort())
        }
        Files.write(path, buffer.array())
    }

    private fun build(
        id: String,
        durationS: Double,
    ): BenchFixture {
        val beatCount = kotlin.math.ceil(durationS / BEAT_SECONDS).toInt()
        val beats =
            (0 until beatCount).map { index ->
                val start = index * BEAT_SECONDS
                val end = minOf(start + BEAT_SECONDS, durationS)
                val definition = index % 2 == 0
                Beat(
                    id = "beat-%02d".format(index + 1),
                    role = if (definition) "Definición" else "Por qué",
                    tIn = start,
                    tOut = end,
                    onScreen = if (definition) "narrative/definition-card" else "text/keyword-pop",
                    stack = if (definition) listOf("text/keyword-pop") else emptyList(),
                    onText = if (definition) "BENCH $id" else " chunk ${index + 1}",
                    voice = "Bench narration beat ${index + 1} for fixture $id measurement",
                    continuityKey = if (index <= 1) "bench-continuity" else null,
                )
            }
        return BenchFixture(
            id = id,
            durationS = durationS,
            script =
                Script(
                    style = "concept-drop",
                    account = "riqueza_mental",
                    duration = durationS,
                    voiceWpm = 155,
                    topic = "Bench fixture $id",
                    beats = beats,
                ),
        )
    }

    private const val W5_DURATION_S: Double = 5.0
    private const val W15_DURATION_S: Double = 15.0
    private const val W45_DURATION_S: Double = 45.0
    private const val RIFF_CHUNK_MARGIN: Int = 36
    private const val FMT_CHUNK_SIZE: Int = 16
    private const val BITS_PER_SAMPLE: Short = 16
    private const val BYTES_PER_SAMPLE: Short = 2
    private const val BEAT_SECONDS: Double = 2.0
    private const val WAV_HEADER_BYTES: Int = 44
    private const val AMPLITUDE: Int = 12_000
    private const val TONE_HZ: Double = 220.0
}
