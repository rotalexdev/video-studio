package com.rotalex.videostudio.core.domain

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RenderBenchDtoTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private fun fingerprint() =
        BenchFingerprint(
            cpuModel = "Fake CPU",
            ramBytes = 1024,
            filesystem = "ext4",
            kernel = "Linux 6.0",
            jdkVersion = "21",
            fastComposeSha256 = "abc123",
            ffmpegVersion = "ffmpeg version fake",
            encoderThreads = "auto:8",
            maxHeapBytes = 2048,
            osName = "Linux",
            osArch = "x86_64",
        )

    @Test
    fun `bench defaults carry schema versions and honest nulls`() {
        val percentiles =
            BenchPercentiles(
                fixtureId = "W15",
                chunkSize = 120,
                samples = 20,
                p50MsPerFrame = 0.2,
                p95MsPerFrame = 0.3,
            )
        assertEquals("nearest-rank", percentiles.method)
        assertEquals(BenchPercentiles.METHOD, percentiles.method)
        assertEquals(100, BenchPercentiles.MIN_SAMPLES_FOR_P99)
        assertNull(percentiles.p99MsPerFrame)

        val run =
            RenderBenchRun(
                fixtureId = "W15",
                fixtureHash = "hash",
                chunkSize = 120,
                repetition = 1,
                warmup = false,
                wallMs = 100,
                frames = 450,
                durationS = 15.0,
                fps = 4500.0,
                rtf = 0.01,
                stages = emptyList(),
                chunks = emptyList(),
                correctnessHash = "deadbeef",
                diskBytes = 3960,
                diskBytesPerFrame = 8.8,
                writeAmplification = 2.0,
            )
        assertNull(run.peakRssBytes)
        assertEquals("W15", run.component1())
        assertEquals(
            1,
            RenderBenchReport(
                fingerprint = fingerprint(),
                protocol = "p",
                density = 4,
                runs = emptyList(),
                percentiles = emptyList(),
            ).schemaVersion,
        )
        val baseline = RenderBenchBaseline(fingerprint = fingerprint(), generatedBy = "test", configs = emptyList())
        assertEquals(1, baseline.schemaVersion)
    }

    @Test
    fun `report and baseline survive a serialization round trip`() {
        val report =
            RenderBenchReport(
                fingerprint = fingerprint(),
                protocol = "warmup=1",
                density = 4,
                runs = emptyList(),
                percentiles = emptyList(),
            )
        val encodedReport = json.encodeToString(report)
        assertTrue(encodedReport.contains("\"schemaVersion\":1"), encodedReport)
        assertEquals(report, json.decodeFromString<RenderBenchReport>(encodedReport))

        val baseline =
            RenderBenchBaseline(
                fingerprint = fingerprint(),
                generatedBy = "dispatch run 42",
                configs =
                    listOf(
                        BenchBaselineConfig(
                            fixtureId = "W15",
                            chunkSize = 120,
                            repetitions = 5,
                            medianWallMs = 100.0,
                            medianFps = 4500.0,
                            medianRtf = 0.01,
                            p50MsPerFrame = 0.2,
                            p95MsPerFrame = 0.3,
                            correctnessHash = "deadbeef",
                        ),
                    ),
            )
        val encodedBaseline = json.encodeToString(baseline)
        assertEquals(baseline, json.decodeFromString<RenderBenchBaseline>(encodedBaseline))
        assertEquals(baseline, baseline.copy())
        assertTrue(baseline.toString().contains("dispatch run 42"))
    }
}
