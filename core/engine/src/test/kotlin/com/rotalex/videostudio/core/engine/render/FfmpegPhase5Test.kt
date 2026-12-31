package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.engine.audio.CommandOutcome
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FfmpegPhase5Test {
    @TempDir
    lateinit var temp: Path

    private class FakeProcess(
        val stdin: OutputStream,
        var exitCodeValue: Int = 0,
        var onWait: (() -> Unit)? = null,
    ) : Process() {
        var destroyed: Boolean = false

        override fun getOutputStream(): OutputStream = stdin

        override fun getErrorStream() = ByteArrayInputStream("fake stderr tail".encodeToByteArray())

        override fun getInputStream() = ByteArrayInputStream(byteArrayOf())

        override fun waitFor(): Int {
            onWait?.invoke()
            return exitCodeValue
        }

        override fun waitFor(
            timeout: Long,
            unit: TimeUnit,
        ): Boolean {
            onWait?.invoke()
            return true
        }

        override fun exitValue(): Int = exitCodeValue

        override fun destroy() {
            destroyed = true
        }

        override fun destroyForcibly(): Process {
            destroyed = true
            return this
        }

        override fun isAlive(): Boolean = false
    }

    private fun writeFrames(
        dir: Path,
        count: Int,
        width: Int = 4,
        height: Int = 2,
    ) {
        Files.createDirectories(dir)
        repeat(count) { index ->
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    image.setRGB(x, y, (0xFF shl 24) or (index * 40 shl 16) or (x * 60 shl 8) or y * 90)
                }
            }
            ImageIO.write(image, "png", dir.resolve("%05d.png".format(index)).toFile())
        }
    }

    private fun wav(): Path {
        val path = temp.resolve("narration.wav")
        BenchFixtures.writeExactWav(path, 1.0)
        return path
    }

    @Test
    fun `streaming rgba writes raw frames in order and succeeds`() {
        val framesDir = temp.resolve("frames")
        writeFrames(framesDir, count = 3)
        val output = temp.resolve("out.mp4")
        val stdin = ByteArrayOutputStream()
        val process =
            FakeProcess(stdin).also { fake ->
                fake.onWait = { Files.write(output, "fake-mp4".encodeToByteArray()) }
            }
        var captured: List<String> = emptyList()
        val encoder =
            FfmpegEncoder(
                binary = Path.of("/fake/ffmpeg"),
                streamProcessFactory = { command ->
                    captured = command
                    process
                },
            )

        val result = encoder.encodeStreaming(framesDir, wav(), output, RawPipeFormat.RGBA)

        assertTrue(result.executed)
        assertEquals(3 * 4 * 2 * 4, stdin.size(), "rgba bytes for 3 frames of 4x2")
        assertTrue(captured.contains("pipe:0"), "$captured")
        assertTrue(captured.contains("rgba"), "$captured")
        assertTrue(Files.isRegularFile(output))
    }

    @Test
    fun `streaming nv12 writes three halves bytes per frame`() {
        val framesDir = temp.resolve("frames")
        writeFrames(framesDir, count = 2)
        val output = temp.resolve("out.mp4")
        val stdin = ByteArrayOutputStream()
        val process =
            FakeProcess(stdin).also { fake ->
                fake.onWait = { Files.write(output, "fake-mp4".encodeToByteArray()) }
            }
        val encoder =
            FfmpegEncoder(
                binary = Path.of("/fake/ffmpeg"),
                streamProcessFactory = { process },
            )

        encoder.encodeStreaming(framesDir, wav(), output, RawPipeFormat.NV12)

        assertEquals(2 * 4 * 2 * 3 / 2, stdin.size(), "nv12 bytes for 2 frames of 4x2")
    }

    @Test
    fun `broken pipe fails the encode and destroys the process`() {
        val framesDir = temp.resolve("frames")
        writeFrames(framesDir, count = 3)
        val broken =
            object : OutputStream() {
                override fun write(b: Int) = throw IOException("pipe closed")

                override fun write(
                    b: ByteArray,
                    off: Int,
                    len: Int,
                ) = throw IOException("pipe closed")
            }
        val process = FakeProcess(broken)
        val encoder =
            FfmpegEncoder(
                binary = Path.of("/fake/ffmpeg"),
                streamProcessFactory = { process },
            )

        val error =
            assertFailsWith<IllegalStateException> {
                encoder.encodeStreaming(framesDir, wav(), temp.resolve("out.mp4"), RawPipeFormat.RGBA)
            }

        assertTrue(error.message.orEmpty().contains("broken pipe"), error.message)
        assertTrue(process.destroyed)
    }

    @Test
    fun `streaming dry run returns the command without a process`() {
        val framesDir = temp.resolve("frames")
        writeFrames(framesDir, count = 1)
        var started = false
        val encoder =
            FfmpegEncoder(
                binary = Path.of("/fake/ffmpeg"),
                streamProcessFactory = {
                    started = true
                    FakeProcess(ByteArrayOutputStream())
                },
            )

        val result =
            encoder.encodeStreaming(framesDir, wav(), temp.resolve("out.mp4"), RawPipeFormat.NV12, dryRun = true)

        assertFalse(result.executed)
        assertFalse(started)
        assertTrue(result.command.contains("nv12"), "${result.command}")
    }

    private inner class SegmentStubRunner : CommandRunner {
        val commands = mutableListOf<List<String>>()
        var segmentEncodes: Int = 0
        var concats: Int = 0

        override fun run(command: List<String>): CommandOutcome {
            commands += command
            val output = Path.of(command.last())
            if (command.contains("concat")) {
                concats++
            } else {
                segmentEncodes++
            }
            Files.write(output, ("segment-bytes-" + commands.size).encodeToByteArray())
            return CommandOutcome(exitCode = 0, stdout = "", stderr = "")
        }
    }

    private fun segmentUnit(
        key: String,
        chunkDir: Path,
    ) = SegmentUnit(key = key, encoderLabel = "libx264:medium:crf18:g60:yuv420p", chunkDir = chunkDir)

    @Test
    fun `segments encode once then serve from cache and re-encode when corrupted`() {
        val chunkDir = temp.resolve("chunk-000")
        Files.createDirectories(chunkDir)
        Files.write(chunkDir.resolve("frame-000.png"), byteArrayOf(1, 2, 3))
        val runner = SegmentStubRunner()
        val encoder = FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = runner)
        val cache = ChunkContentCache(temp.resolve("cas"))
        val unit = segmentUnit("key-seg", chunkDir)
        val wavPath = wav()

        encoder.encodeSegments(listOf(unit), wavPath, temp.resolve("out1.mp4"), cache)
        assertEquals(1, runner.segmentEncodes)
        assertEquals(1, runner.concats)

        encoder.encodeSegments(listOf(unit), wavPath, temp.resolve("out2.mp4"), cache)
        assertEquals(1, runner.segmentEncodes, "second run must hit the cached segment")
        assertEquals(2, runner.concats)

        val cached = cache.getSegment("key-seg", unit.encoderLabel)
        assertTrue(cached != null && Files.isRegularFile(cached), "segment must be cached")
        val bytes = Files.readAllBytes(cached!!)
        bytes[0] = (bytes[0].toInt() xor 0xFF).toByte()
        Files.write(cached, bytes)
        assertEquals(null, cache.getSegment("key-seg", unit.encoderLabel))

        encoder.encodeSegments(listOf(unit), wavPath, temp.resolve("out3.mp4"), cache)
        assertEquals(2, runner.segmentEncodes, "corrupted segment must re-encode")
    }

    @Test
    fun `segment argv carries closed GOP settings`() {
        val chunkDir = temp.resolve("chunk-000")
        Files.createDirectories(chunkDir)
        File(chunkDir.resolve("frame-000.png").toUri()).writeBytes(byteArrayOf(1))
        val runner = SegmentStubRunner()
        val encoder = FfmpegEncoder(binary = Path.of("/fake/ffmpeg"), runner = runner)

        encoder.encodeSegments(
            listOf(segmentUnit("key-seg", chunkDir)),
            wav(),
            temp.resolve("out.mp4"),
            cache = null,
        )

        val segmentCommand = runner.commands.first()
        assertTrue(segmentCommand.contains("-g"), "$segmentCommand")
        assertTrue(segmentCommand.contains("60"), "$segmentCommand")
        assertTrue(segmentCommand.any { it.contains("frame-%03d.png") }, "$segmentCommand")
        val concatCommand = runner.commands.last()
        assertTrue(concatCommand.contains("concat") && concatCommand.contains("copy"), "$concatCommand")
    }
}
