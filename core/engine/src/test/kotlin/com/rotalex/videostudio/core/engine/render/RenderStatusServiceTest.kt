package com.rotalex.videostudio.core.engine.render

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class RenderStatusServiceTest {

    @TempDir
    lateinit var temp: Path

    private val service = RenderStatusService()

    private fun pkg(): Path = temp.resolve("pkg").also { Files.createDirectories(it) }

    private fun chunk(dir: Path, index: Int, pngs: Int, framesFile: Boolean = true): Path {
        val chunkDir = dir.resolve("frames").resolve("chunk-%03d".format(index))
        Files.createDirectories(chunkDir)
        if (framesFile) {
            Files.writeString(chunkDir.resolve("Frames.kt"), "// chunk")
        }
        repeat(pngs) { offset ->
            Files.write(chunkDir.resolve("frame-%03d.png".format(offset)), byteArrayOf(1, 2, 3))
        }
        return chunkDir
    }

    private fun report(dir: Path, gate: Boolean) {
        Files.writeString(
            dir.resolve("render_report.json"),
            """
            {
              "tool": "render_qa",
              "version": "0.1.0",
              "slug": "demo",
              "frames": 900,
              "durationS": 30.0,
              "fps": 30,
              "resolution": "1080x1920",
              "videoCodec": "h264",
              "audioCodec": "aac",
              "sha256": "abc123",
              "gate": $gate,
              "items": []
            }
            """.trimIndent(),
        )
    }

    @Test
    fun missingDirectoryFails() {
        assertFailsWith<IllegalArgumentException> {
            service.status(temp.resolve("nope"))
        }
        val file = temp.resolve("a-file").also { Files.writeString(it, "x") }
        assertFailsWith<IllegalArgumentException> {
            service.status(file)
        }
    }

    @Test
    fun emptyPackageReportsEmpty() {
        val status = service.status(pkg())

        assertEquals("empty", status.state)
        assertEquals(emptyList(), status.chunks)
        assertNull(status.assembledFrames)
        assertEquals(false, status.hasMp4)
        assertEquals(0L, status.mp4Bytes)
        assertNull(status.report)
        assertNull(status.reportError)
    }

    @Test
    fun plannedPackageReportsChunksWithoutPngs() {
        val dir = pkg()
        chunk(dir, 0, pngs = 0)
        chunk(dir, 1, pngs = 0, framesFile = false)

        val status = service.status(dir)

        assertEquals("planned", status.state)
        assertEquals(2, status.chunks.size)
        assertEquals("chunk-000", status.chunks[0].chunk)
        assertEquals(true, status.chunks[0].framesFile)
        assertEquals(0, status.chunks[0].pngCount)
        assertEquals(false, status.chunks[1].framesFile)
    }

    @Test
    fun partiallyRenderedPackageReportsRendering() {
        val dir = pkg()
        chunk(dir, 0, pngs = 120)
        chunk(dir, 1, pngs = 3)

        val status = service.status(dir)

        assertEquals("rendering", status.state)
        assertEquals(120, status.chunks[0].pngCount)
        assertEquals(3, status.chunks[1].pngCount)
    }

    @Test
    fun assembledIndexReportsAssembledCount() {
        val dir = pkg()
        chunk(dir, 0, pngs = 2)
        Files.writeString(dir.resolve("frames").resolve("00000.png"), "png")
        Files.writeString(dir.resolve("frames").resolve("00001.png"), "png")
        Files.writeString(
            dir.resolve("frames").resolve("index.json"),
            """{"frames":[{"frame":0,"name":"00000.png","sha256":"a"},{"frame":1,"name":"00001.png","sha256":"b"}]}""",
        )

        val status = service.status(dir)

        assertEquals("assembled", status.state)
        assertEquals(2, status.assembledFrames)
    }

    @Test
    fun mp4WithoutReportReportsEncoded() {
        val dir = pkg()
        Files.write(dir.resolve("render.mp4"), byteArrayOf(1, 2, 3, 4))

        val status = service.status(dir)

        assertEquals("encoded", status.state)
        assertEquals(true, status.hasMp4)
        assertEquals(4L, status.mp4Bytes)
        assertNull(status.report)
    }

    @Test
    fun reportGateDecidesPassedOrFailed() {
        val passedDir = pkg()
        Files.write(passedDir.resolve("render.mp4"), byteArrayOf(1))
        report(passedDir, gate = true)

        val passed = service.status(passedDir)
        assertEquals("passed", passed.state)
        assertEquals("demo", passed.report?.slug)
        assertEquals(900, passed.report?.frames)
        assertEquals(true, passed.report?.gate)
        assertNull(passed.reportError)

        val failedDir = temp.resolve("pkg-failed").also { Files.createDirectories(it) }
        report(failedDir, gate = false)

        val failed = service.status(failedDir)
        assertEquals("failed", failed.state)
        assertEquals(false, failed.report?.gate)
    }

    @Test
    fun malformedReportIsSurfacedWithoutMaskingArtifacts() {
        val dir = pkg()
        Files.write(dir.resolve("render.mp4"), byteArrayOf(1, 2))
        Files.writeString(dir.resolve("render_report.json"), "{not json")

        val status = service.status(dir)

        assertEquals("encoded", status.state)
        assertNull(status.report)
        assertNotNull(status.reportError)
        assertTrue(status.reportError!!.isNotBlank())
    }
}
