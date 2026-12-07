package com.rotalex.videostudio.core.engine.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AudioQaTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `analyzer reads mono stats`() {
        val dir = Files.createDirectories(temp.resolve("wav"))
        val path = dir.resolve("tone.wav")
        writeWav(path, List(24000) { 12000.toShort() })

        val stats = WavAnalyzer().analyze(path)

        assertEquals(1.0, stats.durationS)
        assertEquals(0.3662, stats.peak)
        assertEquals(24000, stats.rate)
        assertEquals(1, stats.channels)
        assertEquals(1.0, stats.rmsFinRatio)
        assertEquals(0.0, stats.tailSilencePct)
    }

    @Test
    fun `analyzer mixes stereo down to mono`() {
        val dir = Files.createDirectories(temp.resolve("wav"))
        val path = dir.resolve("stereo.wav")
        val interleaved = List(24000) { frame ->
            if (frame % 2 == 0) 10000.toShort() else 5000.toShort()
        }
        writeWav(path, interleaved, channels = 2)

        val stats = WavAnalyzer().analyze(path)

        assertEquals(2, stats.channels)
        assertEquals(0.2289, stats.peak)
        assertEquals(0.5, stats.durationS)
    }

    @Test
    fun `analyzer rejects non 16-bit samples`() {
        val dir = Files.createDirectories(temp.resolve("wav"))
        val path = dir.resolve("eight.wav")
        writeWav8(path)

        assertFailsWith<IllegalArgumentException> {
            WavAnalyzer().analyze(path)
        }
    }

    @Test
    fun `clean package has no findings`() {
        val dir = payload(
            listOf(
                BeatSpec("b1", TEN_WORDS, wavSeconds = 2.4, toneSeconds = 2.1),
                BeatSpec("b2", TEN_WORDS, wavSeconds = 2.4, toneSeconds = 2.1),
            ),
            wpmEst = 250,
        )

        val report = AudioQaAnalyzer().analyze(dir)

        assertTrue(report.findings.isEmpty(), "${report.findings}")
        assertEquals(1, report.packageCount)
        assertEquals(2, report.beatCount)
        assertEquals("OK", report.packages.single().state)
        assertEquals(1.0, report.packages.single().beats.first().durationRatio)
    }

    @Test
    fun `truncated beat fails A2-truncado`() {
        val dir = payload(
            listOf(
                BeatSpec("b1", TEN_WORDS, wavSeconds = 2.4, toneSeconds = 2.1),
                BeatSpec("b2", TEN_WORDS, wavSeconds = 1.0, toneSeconds = 0.7),
            ),
            wpmEst = 353,
        )

        val report = AudioQaAnalyzer().analyze(dir)

        assertEquals(listOf("A2-truncado"), report.findings.map { it.rule })
        assertEquals("FAIL", report.findings.single().severity)
        assertTrue(report.findings.single().detail.contains("pkgx/b2"))
        assertTrue(report.findings.single().detail.contains("59%"), report.findings.single().detail)
        assertEquals(1, report.fails)
    }

    @Test
    fun `clipped beat fails A4-clip`() {
        val dir = payload(
            listOf(BeatSpec("b1", TEN_WORDS, wavSeconds = 2.4, toneSeconds = 2.1, amplitude = 32767)),
            wpmEst = 250,
        )

        val report = AudioQaAnalyzer().analyze(dir)

        assertEquals(listOf("A4-clip"), report.findings.map { it.rule })
    }

    @Test
    fun `duration mismatch fails A1-integridad`() {
        val dir = payload(
            listOf(
                BeatSpec("b1", TEN_WORDS, wavSeconds = 2.4, toneSeconds = 2.1, manifestDuration = 9.9),
            ),
            wpmEst = 250,
        )

        val report = AudioQaAnalyzer().analyze(dir)

        assertEquals(listOf("A1-integridad"), report.findings.map { it.rule })
    }

    @Test
    fun `missing wav fails A1-falta`() {
        val dir = payload(
            listOf(BeatSpec("b1", TEN_WORDS, wavSeconds = 2.4, toneSeconds = 2.1, writeWav = false)),
            wpmEst = 250,
        )

        val report = AudioQaAnalyzer().analyze(dir)

        assertEquals(listOf("A1-falta"), report.findings.map { it.rule })
        assertTrue(report.packages.single().beats.isEmpty())
    }

    @Test
    fun `abrupt end warns A3-corte`() {
        val dir = payload(
            listOf(BeatSpec("b1", TEN_WORDS, wavSeconds = 2.4, toneSeconds = 2.4)),
            wpmEst = 250,
        )

        val report = AudioQaAnalyzer().analyze(dir)

        assertEquals(listOf("A3-corte"), report.findings.map { it.rule })
        assertEquals("WARN", report.findings.single().severity)
        assertEquals(0, report.fails)
    }

    @Test
    fun `exception downgrades a fail to accepted`() {
        val dir = payload(
            listOf(
                BeatSpec("b1", TEN_WORDS, wavSeconds = 2.4, toneSeconds = 2.1),
                BeatSpec("b2", TEN_WORDS, wavSeconds = 1.0, toneSeconds = 0.7),
            ),
            wpmEst = 353,
        )
        Files.writeString(
            dir.resolve("reportes").resolve("qa_audio_excepciones.yml"),
            """
            - pkg: pkgx
              beat: b2
              regla: A2-truncado
              nota: operator accepted
            """.trimIndent(),
        )

        val report = AudioQaAnalyzer().analyze(dir)

        assertEquals(0, report.fails)
        assertEquals(1, report.accepted)
        assertEquals("ACCEPTED", report.findings.single().severity)
        assertEquals("operator accepted", report.findings.single().note)
        assertEquals("OK-accepted", report.packages.single().state)
    }

    @Test
    fun `stale packages are excluded unless includeStale`() {
        val dir = payload(
            listOf(BeatSpec("b1", TEN_WORDS, wavSeconds = 2.4, toneSeconds = 2.1)),
            wpmEst = 250,
            manifestSha = "deadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeef",
        )

        val excluded = AudioQaAnalyzer().analyze(dir)
        val included = AudioQaAnalyzer().analyze(dir, includeStale = true)

        assertEquals(0, excluded.packageCount)
        assertEquals(1, included.packageCount)
        assertFalse(included.packages.single().current)
    }

    private data class BeatSpec(
        val id: String,
        val text: String,
        val wavSeconds: Double,
        val toneSeconds: Double,
        val amplitude: Int = 12000,
        val manifestDuration: Double = wavSeconds,
        val writeWav: Boolean = true,
    )

    private fun payload(
        beats: List<BeatSpec>,
        wpmEst: Int,
        manifestSha: String? = null,
    ): Path {
        val dir = temp.resolve("payload-${System.nanoTime()}")
        val guiones = Files.createDirectories(dir.resolve("guiones"))
        val reportes = Files.createDirectories(dir.resolve("reportes"))
        val pkg = Files.createDirectories(dir.resolve("salidas").resolve("pkgx"))
        Files.createDirectories(pkg.resolve("audio"))

        val guion = guiones.resolve("guion-alpha-demo.yaml")
        Files.writeString(guion, "estilo: concept-drop\n")
        val sha = manifestSha ?: sha256(guion)

        val replan = beats.joinToString("\n") { beat ->
            "  - id: ${beat.id}\n    voz: \"${beat.text}\""
        }
        Files.writeString(
            pkg.resolve("guion-replanado.yaml"),
            "estilo: concept-drop\ncuenta: demo\nbeats:\n$replan\n",
        )

        val perBeat = beats.joinToString(",\n") { beat ->
            "\"${beat.id}\": {\"wav\": \"audio/${beat.id}.wav\", \"duracion_s\": ${beat.manifestDuration}}"
        }
        Files.writeString(
            pkg.resolve("manifest.json"),
            """{"guion":{"file":"guion-alpha-demo.yaml","sha256":"$sha"},""" +
                """"voz":{"wpm_est":$wpmEst},"audio":{"per_beat":{$perBeat}}}""",
        )

        for (beat in beats) {
            if (beat.writeWav) {
                writeToneSilence(
                    pkg.resolve("audio").resolve("${beat.id}.wav"),
                    totalSeconds = beat.wavSeconds,
                    toneSeconds = beat.toneSeconds,
                    amplitude = beat.amplitude,
                )
            }
        }
        return dir
    }

    private fun writeToneSilence(path: Path, totalSeconds: Double, toneSeconds: Double, amplitude: Int) {
        val rate = 24000
        val total = (totalSeconds * rate).toInt()
        val tone = (toneSeconds * rate).toInt()
        val samples = List(total) { index ->
            if (index < tone) {
                (amplitude * sin(2.0 * PI * 440.0 * index / rate)).roundToInt().toShort()
            } else {
                0.toShort()
            }
        }
        writeWav(path, samples, rate = rate, channels = 1)
    }

    private fun writeWav(path: Path, samples: List<Short>, rate: Int = 24000, channels: Int = 1) {
        val dataSize = samples.size * 2
        val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(channels.toShort())
        buffer.putInt(rate)
        buffer.putInt(rate * channels * 2)
        buffer.putShort((channels * 2).toShort())
        buffer.putShort(16)
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        for (sample in samples) buffer.putShort(sample)
        Files.createDirectories(path.parent)
        Files.write(path, buffer.array())
    }

    private fun writeWav8(path: Path) {
        val rate = 24000
        val dataSize = rate
        val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(1)
        buffer.putInt(rate)
        buffer.putInt(rate)
        buffer.putShort(1)
        buffer.putShort(8)
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        repeat(dataSize) { buffer.put(128.toByte()) }
        Files.createDirectories(path.parent)
        Files.write(path, buffer.array())
    }

    private fun sha256(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val TEN_WORDS = "uno dos tres cuatro cinco seis siete ocho nueve diez"
    }
}
