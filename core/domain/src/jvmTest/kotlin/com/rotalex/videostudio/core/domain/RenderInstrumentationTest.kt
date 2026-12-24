package com.rotalex.videostudio.core.domain

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RenderInstrumentationTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `instrumentation defaults carry schema version one`() {
        val instrumentation =
            RenderInstrumentation(
                totalMs = 42,
                stages = listOf(RenderStageTiming(stage = "plan", durationMs = 3)),
                chunks =
                    listOf(
                        RenderChunkTiming(
                            chunkIndex = 0,
                            durationMs = 7,
                            attempts = 2,
                            pngCount = 120,
                            pngBytes = 3960,
                            cacheHit = false,
                        ),
                    ),
                binaries =
                    listOf(
                        RenderBinaryIdentity(name = "ffmpeg", path = "/usr/bin/ffmpeg", sha256 = "abc123"),
                        RenderBinaryIdentity(name = "fast-compose", path = "/fake/fast-compose"),
                    ),
                cacheHits = 0,
                cacheMisses = 1,
                narrationDurationS = 4.0,
                plannedDurationS = 4.0,
                audioDeltaS = 0.0,
            )

        assertEquals(1, instrumentation.schemaVersion)
        assertEquals(RenderInstrumentation.SCHEMA_VERSION, instrumentation.schemaVersion)
        assertEquals("plan", instrumentation.stages.single().component1())
        assertEquals(3L, instrumentation.stages.single().component2())
        assertNull(instrumentation.binaries[1].sha256)
        assertEquals("abc123", instrumentation.binaries[0].sha256)
        assertEquals(false, instrumentation.chunks.single().cacheHit)
    }

    @Test
    fun `render results keep additive defaults for older payloads`() {
        val fastCompose =
            FastComposeResult(
                chunkIndex = 0,
                outputDir = "/tmp/chunk-000",
                pngCount = 120,
                width = 1080,
                height = 1920,
                files = listOf("frame-000.png"),
            )
        assertEquals(1, fastCompose.attempts)
        assertEquals("/tmp/chunk-000", fastCompose.component2())

        val report =
            RenderQaReport(
                slug = "demo",
                frames = 120,
                durationS = 4.0,
                fps = 30,
                resolution = "1080x1920",
                videoCodec = "h264",
                audioCodec = "aac",
                sha256 = "deadbeef",
                gate = true,
                items = listOf(RenderQaItem(name = "fps exact", ok = true, detail = "30/1")),
            )
        assertNull(report.instrumentation)
        assertEquals(emptyList(), report.warnings)
    }

    @Test
    fun `instrumentation survives a round trip inside the qa report`() {
        val instrumentation =
            RenderInstrumentation(
                totalMs = 100,
                stages = listOf(RenderStageTiming(stage = "qa", durationMs = 9)),
                chunks = emptyList(),
                binaries = emptyList(),
                cacheHits = 1,
                cacheMisses = 0,
                narrationDurationS = 4.0,
                plannedDurationS = 4.0,
                audioDeltaS = 0.0,
            )
        val report =
            RenderQaReport(
                slug = "demo",
                frames = 120,
                durationS = 4.0,
                fps = 30,
                resolution = "1080x1920",
                videoCodec = "h264",
                audioCodec = "aac",
                sha256 = "deadbeef",
                gate = true,
                items = emptyList(),
                instrumentation = instrumentation,
            )

        val encoded = json.encodeToString(report)
        assertTrue(encoded.contains("\"schemaVersion\":1"), encoded)
        assertTrue(encoded.contains("\"audioDeltaS\":0.0"), encoded)
        assertEquals(report, json.decodeFromString<RenderQaReport>(encoded))
        assertEquals(instrumentation, report.copy().instrumentation)
        assertEquals(instrumentation.hashCode(), instrumentation.copy().hashCode())
        assertTrue(instrumentation.toString().contains("cacheHits=1"))
    }
}
