package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.BenchFingerprint
import com.rotalex.videostudio.core.domain.BenchPercentiles
import com.rotalex.videostudio.core.domain.RenderBenchReport
import com.rotalex.videostudio.core.domain.RenderBenchRun
import com.rotalex.videostudio.core.domain.RenderStageTiming
import com.rotalex.videostudio.core.engine.audio.CommandOutcome
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RenderBenchTest {
    @TempDir
    lateinit var temp: Path

    private inner class ScriptedRunner(
        var corruptAfterRenders: Int = Int.MAX_VALUE,
    ) : CommandRunner {
        var renders: Int = 0

        override fun run(command: List<String>): CommandOutcome =
            when {
                command.any { it.contains("ffprobe") } -> {
                    val mp4 = command.last()
                    val fixture = Regex("/(W5|W15|W45)-").find(mp4)?.groupValues?.get(1) ?: "W15"
                    val spec = BenchFixtures.fixture(fixture)
                    CommandOutcome(exitCode = 0, stdout = probeJson(spec.frames, spec.durationS), stderr = "")
                }

                command.any { it.contains("volumedetect") } -> {
                    CommandOutcome(exitCode = 0, stdout = "", stderr = "mean_volume: -24.1 dB")
                }

                command.any { it == "-framerate" } -> {
                    Files.write(Path.of(command.last()), "fake-mp4".encodeToByteArray())
                    CommandOutcome(exitCode = 0, stdout = "", stderr = "")
                }

                command[1] == "render" -> renderChunk(command)
                else -> CommandOutcome(exitCode = 0, stdout = "", stderr = "")
            }

        private fun renderChunk(command: List<String>): CommandOutcome {
            renders++
            val outDir = Path.of(command[command.indexOf("-o") + 1])
            Files.createDirectories(outDir)
            val framesFile = Path.of(command[2])
            val sequence =
                Regex("sequenceOf\\(([0-9, ]*)\\)")
                    .find(Files.readString(framesFile))
                    ?.groupValues
                    ?.get(1)
                    .orEmpty()
            val count = if (sequence.isBlank()) 0 else sequence.split(",").size
            repeat(count) { index ->
                val bytes = pngBytes(1080, 1920)
                if (renders > corruptAfterRenders && index == 0) {
                    bytes[30] = (bytes[30].toInt() xor 0xFF).toByte()
                }
                Files.write(outDir.resolve("frame-%03d.png".format(index)), bytes)
            }
            return CommandOutcome(exitCode = 0, stdout = "{}", stderr = "")
        }
    }

    private fun pngBytes(
        width: Int,
        height: Int,
    ): ByteArray {
        val buffer = ByteBuffer.allocate(33).order(ByteOrder.BIG_ENDIAN)
        buffer.put(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))
        buffer.putInt(13)
        buffer.put("IHDR".encodeToByteArray())
        buffer.putInt(width)
        buffer.putInt(height)
        buffer.put(byteArrayOf(8, 2, 0, 0, 0))
        buffer.putInt(0)
        return buffer.array()
    }

    private fun probeJson(
        frames: Int,
        durationS: Double,
    ): String {
        val formatted = String.format(Locale.ROOT, "%.6f", durationS)
        return """
            {"streams":[
              {"codec_type":"video","codec_name":"h264","width":1080,"height":1920,
               "r_frame_rate":"30/1","nb_frames":"$frames","duration":"$formatted","pix_fmt":"yuv420p"},
              {"codec_type":"audio","codec_name":"aac","sample_rate":"48000","duration":"$formatted"}
            ],"format":{"bit_rate":"1450000","duration":"$formatted"}}
            """.trimIndent()
    }

    private fun fakeFingerprint(): BenchFingerprint =
        BenchFingerprint(
            cpuModel = "Fake CPU",
            ramBytes = 1024,
            filesystem = "tmpfs",
            kernel = "Linux test",
            jdkVersion = "21",
            fastComposeSha256 = "abc123",
            ffmpegVersion = "ffmpeg version fake",
            encoderThreads = "auto:8",
            maxHeapBytes = 1024,
            osName = "Linux",
            osArch = "x86_64",
        )

    private fun bench(
        stub: ScriptedRunner,
        ffmpeg: () -> Path? = { Path.of("/fake/ffmpeg") },
    ): RenderBench {
        val listener = AtomicLong(0)
        val bin = temp.resolve("fake-fast-compose")
        Files.writeString(bin, "fake-binary")
        return RenderBench(
            serviceProvider = {
                RenderVideoService(
                    fastCompose =
                        FastComposeRunner(
                            workspaceRoot = temp,
                            envFastComposeBin = bin.toString(),
                            pathEntries = emptyList(),
                            runner = stub,
                        ),
                    encoder = FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = stub),
                    qa =
                        RenderQa(
                            ffprobeBinary = Path.of("/fake/ffprobe"),
                            ffmpegBinary = Path.of("/fake/ffmpeg"),
                            runner = stub,
                        ),
                )
            },
            ticker = { listener.addAndGet(10_000_000L) },
            rssPeakDuring = { block ->
                block()
                123_456L
            },
            ffmpegBin = ffmpeg,
            fingerprintProvider = { _, _ -> fakeFingerprint() },
        )
    }

    private fun config(
        fixtures: List<BenchFixture>,
        chunkSizes: (String) -> List<Int>,
    ): RenderBenchConfig =
        RenderBenchConfig(
            fixtures = fixtures,
            chunkSizes = chunkSizes,
            density = 4,
            workspaceRoot = temp,
            workDir = temp.resolve("bench-work"),
        )

    @Test
    fun `protocol runs warmup then ABBA repetitions with hard correctness`() {
        val stub = ScriptedRunner()
        val report =
            bench(stub).run(
                config(listOf(BenchFixtures.fixture("W15"))) { listOf(60, 120, 240) },
            )

        assertEquals(16, report.runs.size)
        assertTrue(report.runs.first().warmup)
        assertEquals(60, report.runs.first().chunkSize)
        val measured = report.runs.filter { !it.warmup }
        assertEquals(
            listOf(60, 120, 240, 240, 120, 60, 60, 120, 240, 240, 120, 60, 60, 120, 240),
            measured.map { it.chunkSize },
        )
        assertTrue(measured.groupBy { it.chunkSize }.values.all { it.size == 5 })
        assertEquals(1, measured.map { it.correctnessHash }.distinct().size)
        assertEquals(123_456L, measured.first().peakRssBytes)
        assertTrue(measured.first().diskBytes > 0)
        assertTrue(measured.first().writeAmplification > 0.0)

        val percentiles = report.percentiles.single { it.chunkSize == 120 }
        assertEquals(20, percentiles.samples)
        assertNull(percentiles.p99MsPerFrame)
        assertTrue(percentiles.p50MsPerFrame >= 0.0)
    }

    @Test
    fun `correctness hash mismatch across repetitions fails the bench`() {
        val stub = ScriptedRunner(corruptAfterRenders = 4)

        val error =
            assertFailsWith<IllegalStateException> {
                bench(stub).run(config(listOf(BenchFixtures.fixture("W5"))) { listOf(120) })
            }

        assertTrue(error.message.orEmpty().contains("correctness hash mismatch"), error.message)
    }

    @Test
    fun `missing binaries fail explicit before any render`() {
        val stub = ScriptedRunner()
        val missingFastCompose =
            RenderBench(
                serviceProvider = {
                    RenderVideoService(
                        fastCompose =
                            FastComposeRunner(
                                workspaceRoot = temp,
                                envFastComposeBin = temp.resolve("does-not-exist").toString(),
                                pathEntries = emptyList(),
                                runner = stub,
                            ),
                        encoder = FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = stub),
                        qa =
                            RenderQa(
                                ffprobeBinary = Path.of("/fake/ffprobe"),
                                ffmpegBinary = Path.of("/fake/ffmpeg"),
                                runner = stub,
                            ),
                    )
                },
                fingerprintProvider = { _, _ -> fakeFingerprint() },
            )
        val error =
            assertFailsWith<IllegalStateException> {
                missingFastCompose.run(config(listOf(BenchFixtures.fixture("W5"))) { listOf(120) })
            }
        assertTrue(error.message.orEmpty().contains("fast-compose binary"), error.message)
        assertEquals(0, stub.renders)

        val missingFfmpegError =
            assertFailsWith<IllegalStateException> {
                bench(ScriptedRunner(), ffmpeg = { null })
                    .run(config(listOf(BenchFixtures.fixture("W5"))) { listOf(120) })
            }
        assertTrue(missingFfmpegError.message.orEmpty().contains("ffmpeg binary"), missingFfmpegError.message)
    }

    @Test
    fun `sequence and percentile helpers follow the declared protocol`() {
        assertEquals(5, benchRepetitionsFor("W15"))
        assertEquals(3, benchRepetitionsFor("W45"))
        val sequence = benchSequence(listOf(60, 120), repetitions = 2)
        assertEquals(
            listOf(
                BenchRunSpec(60, 0, true),
                BenchRunSpec(60, 1, false),
                BenchRunSpec(120, 1, false),
                BenchRunSpec(120, 2, false),
                BenchRunSpec(60, 2, false),
            ),
            sequence,
        )
        val samples = (1..100).map { it.toDouble() }
        assertEquals(50.0, percentileNearestRank(samples, 50.0))
        assertEquals(95.0, percentileNearestRank(samples, 95.0))
        assertEquals(99.0, percentileNearestRank(samples, 99.0))
        assertEquals(20.0, percentileNearestRank(listOf(10.0, 20.0, 30.0, 40.0), 50.0))
        assertEquals(30.0, medianOf(listOf(10.0, 20.0, 30.0, 40.0)))
    }

    @Test
    fun `baseline derivation and csv follow the report`() {
        fun run(
            wallMs: Long,
            hash: String,
        ) = RenderBenchRun(
            fixtureId = "W15",
            fixtureHash = "fixturehash",
            chunkSize = 120,
            repetition = 1,
            warmup = false,
            wallMs = wallMs,
            frames = 450,
            durationS = 15.0,
            fps = 450.0,
            rtf = 1.0,
            stages = listOf(RenderStageTiming("plan", 1)),
            chunks =
                listOf(
                    com.rotalex.videostudio.core.domain.BenchChunkSample(
                        chunkIndex = 0,
                        frameCount = 120,
                        durationMs = 24,
                        msPerFrame = 0.2,
                        attempts = 1,
                        pngBytes = 3960,
                    ),
                ),
            correctnessHash = hash,
            peakRssBytes = 777,
            diskBytes = 3960,
            diskBytesPerFrame = 8.8,
            writeAmplification = 2.0,
        )
        val report =
            RenderBenchReport(
                fingerprint = fakeFingerprint(),
                protocol = "test",
                density = 4,
                runs = listOf(run(100, "hash-a"), run(200, "hash-a"), run(300, "hash-a")),
                percentiles =
                    listOf(
                        BenchPercentiles(
                            fixtureId = "W15",
                            chunkSize = 120,
                            samples = 12,
                            p50MsPerFrame = 0.2,
                            p95MsPerFrame = 0.2,
                        ),
                    ),
            )

        val baseline = RenderBenchBaselineDeriver.derive(report, generatedBy = "test-run")
        assertEquals("test-run", baseline.generatedBy)
        val config = baseline.configs.single()
        assertEquals(3, config.repetitions)
        assertEquals(200.0, config.medianWallMs)
        assertEquals("hash-a", config.correctnessHash)
        assertEquals(777L, config.peakRssBytes)
        assertNull(config.p99MsPerFrame)

        val csv = RenderBenchCsv.render(report)
        val lines = csv.trim().lines()
        assertTrue(lines.first().startsWith("fixture_id,fixture_hash"), lines.first())
        assertEquals(1 + 3 * 2, lines.size)
        assertNotNull(csv.lines().last())
    }

    @Test
    fun `fingerprint collector records version and binary hash`() {
        val bin = temp.resolve("fake-ffmpeg")
        Files.writeString(bin, "fake-ffmpeg-binary")
        val runner =
            CommandRunner { command ->
                assertEquals("-version", command[1])
                CommandOutcome(exitCode = 0, stdout = "ffmpeg version 7.0-test\n", stderr = "")
            }
        val fcBin = temp.resolve("fake-fast-compose")
        Files.writeString(fcBin, "fake-fc")

        val fingerprint = BenchFingerprintCollector.collect(fcBin, bin, runner, temp)

        assertEquals("ffmpeg version 7.0-test", fingerprint.ffmpegVersion)
        assertEquals(sha256Hex("fake-fc".encodeToByteArray()), fingerprint.fastComposeSha256)
        assertTrue(fingerprint.cpuModel.isNotBlank())
        assertTrue(fingerprint.ramBytes >= 0, "${fingerprint.ramBytes}")
        assertTrue(fingerprint.jdkVersion.isNotBlank() && fingerprint.filesystem.isNotBlank())
        assertTrue(fingerprint.encoderThreads.startsWith("auto:"))
    }
}
