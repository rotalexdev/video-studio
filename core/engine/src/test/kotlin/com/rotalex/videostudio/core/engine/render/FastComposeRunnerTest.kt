package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.engine.audio.CommandOutcome
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class FastComposeRunnerTest {
    @TempDir
    lateinit var temp: Path

    private inner class StubRunnerProbe(
        var failuresBeforeSuccess: Int = 0,
        var pngCount: Int = 3,
        var pngWidth: Int = 1080,
        var pngHeight: Int = 1920,
        var stdout: String = "{}",
        var stderr: String = "boom",
    ) {
        val commands = mutableListOf<List<String>>()
        var calls = 0

        val runner: CommandRunner = mockk<CommandRunner>().also { mock ->
            every { mock.run(any()) } answers {
                val probe = this@StubRunnerProbe
                val command = firstArg<List<String>>()
                probe.calls++
                probe.commands += command
                if (probe.calls <= probe.failuresBeforeSuccess) {
                    return@answers CommandOutcome(exitCode = 1, stdout = "", stderr = probe.stderr)
                }
                val outDir = Path.of(command[command.indexOf("-o") + 1])
                Files.createDirectories(outDir)
                repeat(probe.pngCount) { index ->
                    Files.write(
                        outDir.resolve("frame-%03d.png".format(index)),
                        pngBytes(probe.pngWidth, probe.pngHeight),
                    )
                }
                CommandOutcome(exitCode = 0, stdout = probe.stdout, stderr = "")
            }
        }
    }

    private fun pngBytes(width: Int, height: Int): ByteArray {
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

    private fun framesFile(): Path {
        val file = temp.resolve("Frames.kt")
        Files.writeString(file, "// frames")
        return file
    }

    private fun runner(
        stub: StubRunnerProbe,
        envBin: String? = "/fake/fast-compose",
        pathEntries: List<Path> = emptyList(),
        maxAttempts: Int = 2,
    ): FastComposeRunner = FastComposeRunner(
        workspaceRoot = temp,
        envFastComposeBin = envBin,
        pathEntries = pathEntries,
        runner = stub.runner,
        maxAttempts = maxAttempts,
    )

    private fun argValue(command: List<String>, flag: String): String {
        val index = command.indexOf(flag)
        assertTrue(index >= 0, "missing $flag in $command")
        return command[index + 1]
    }

    @Test
    fun `render builds the legacy argv and validates png output`() {
        val stub = StubRunnerProbe()
        val outDir = temp.resolve("chunk-000")

        val result = runner(stub).render(
            framesFile = framesFile(),
            outputDir = outDir,
            chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 3),
        )

        val command = stub.commands.single()
        assertEquals(Path.of("/fake/fast-compose").toString(), command[0])
        assertEquals("render", command[1])
        assertEquals("4", argValue(command, "--density"))
        assertEquals("270x480", argValue(command, "--size"))
        assertEquals("0", argValue(command, "--wait"))
        assertTrue("--no-progress" in command)
        assertTrue("--json" in command)

        assertEquals(3, result.pngCount)
        assertEquals(1080, result.width)
        assertEquals(1920, result.height)
        assertEquals(3, result.files.size)
        assertTrue(Files.isRegularFile(outDir.resolve("fast-compose.log")))
    }

    @Test
    fun `transient failure is retried within the attempt bound`() {
        val stub = StubRunnerProbe(failuresBeforeSuccess = 1)

        val result = runner(stub).render(
            framesFile = framesFile(),
            outputDir = temp.resolve("out"),
            chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 3),
        )

        assertEquals(2, stub.calls)
        assertEquals(3, result.pngCount)
    }

    @Test
    fun `persistent failure exhausts attempts and surfaces stderr`() {
        val stub = StubRunnerProbe(failuresBeforeSuccess = 5)

        val error = assertFailsWith<IllegalStateException> {
            runner(stub).render(
                framesFile = framesFile(),
                outputDir = temp.resolve("out"),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 3),
            )
        }

        assertEquals(2, stub.calls)
        assertTrue(error.message!!.contains("boom"), error.message)
    }

    @Test
    fun `wrong png count fails validation`() {
        val stub = StubRunnerProbe(pngCount = 2)

        val error = assertFailsWith<IllegalStateException> {
            runner(stub).render(
                framesFile = framesFile(),
                outputDir = temp.resolve("out"),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 3),
            )
        }

        assertTrue(error.message!!.contains("expected 3"), error.message)
    }

    @Test
    fun `wrong png dimensions fail validation`() {
        val stub = StubRunnerProbe(pngWidth = 100, pngHeight = 100)

        val error = assertFailsWith<IllegalStateException> {
            runner(stub).render(
                framesFile = framesFile(),
                outputDir = temp.resolve("out"),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 3),
            )
        }

        assertTrue(error.message!!.contains("1080x1920"), error.message)
    }

    @Test
    fun `unreadable json output fails validation`() {
        val stub = StubRunnerProbe(stdout = "not json")

        val error = assertFailsWith<IllegalStateException> {
            runner(stub).render(
                framesFile = framesFile(),
                outputDir = temp.resolve("out"),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 3),
            )
        }

        assertTrue(error.message!!.contains("JSON"), error.message)
    }

    @Test
    fun `missing frames file is rejected before running`() {
        val stub = StubRunnerProbe()

        assertFailsWith<IllegalArgumentException> {
            runner(stub).render(
                framesFile = temp.resolve("missing.kt"),
                outputDir = temp.resolve("out"),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 3),
            )
        }
        assertEquals(0, stub.calls)
    }

    @Test
    fun `binary resolution prefers env then path then tools`() {
        val envBin = temp.resolve("env-fast-compose")
        Files.writeString(envBin, "#!/bin/sh\n")
        File(envBin.toUri()).setExecutable(true)
        val binDir = Files.createDirectories(temp.resolve("bin"))
        val pathTool = binDir.resolve("fast-compose")
        Files.writeString(pathTool, "#!/bin/sh\n")
        File(pathTool.toUri()).setExecutable(true)
        val toolsBin = temp.resolve("tools").resolve("fast-compose").resolve("bin").resolve("fast-compose")
        Files.createDirectories(toolsBin.parent)
        Files.writeString(toolsBin, "#!/bin/sh\n")
        File(toolsBin.toUri()).setExecutable(true)

        val withEnv = FastComposeRunner(
            workspaceRoot = temp,
            envFastComposeBin = envBin.toString(),
            pathEntries = listOf(binDir),
            runner = StubRunnerProbe().runner,
        )
        assertEquals(envBin, withEnv.resolveBinary())

        val withPath = FastComposeRunner(
            workspaceRoot = temp,
            envFastComposeBin = null,
            pathEntries = listOf(binDir),
            runner = StubRunnerProbe().runner,
        )
        assertEquals(pathTool, withPath.resolveBinary())

        val withTools = FastComposeRunner(
            workspaceRoot = temp,
            envFastComposeBin = null,
            pathEntries = emptyList(),
            runner = StubRunnerProbe().runner,
        )
        assertEquals(toolsBin, withTools.resolveBinary())
    }

    @Test
    fun `missing binary fails before running anything`() {
        val stub = StubRunnerProbe()
        val missing = FastComposeRunner(
            workspaceRoot = temp.resolve("empty-ws"),
            envFastComposeBin = null,
            pathEntries = emptyList(),
            runner = stub.runner,
        )

        val error = assertFailsWith<IllegalStateException> {
            missing.render(
                framesFile = framesFile(),
                outputDir = temp.resolve("out"),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 3),
            )
        }

        assertTrue(error.message!!.contains("not found"), error.message)
        assertEquals(0, stub.calls)
    }
}

class FrameAssemblerTest {
    @TempDir
    lateinit var temp: Path

    private fun pngAt(dir: Path, name: String, content: String): Path {
        Files.createDirectories(dir)
        val path = dir.resolve(name)
        Files.write(path, content.encodeToByteArray())
        return path
    }

    @Test
    fun `assembly renames continuously and writes the sha index`() {
        val chunk0 = temp.resolve("chunk-000-src")
        val chunk1 = temp.resolve("chunk-001-src")
        pngAt(chunk0, "a.png", "zero")
        pngAt(chunk0, "b.png", "one")
        pngAt(chunk1, "c.png", "two")
        pngAt(chunk1, "d.png", "three")
        val dest = temp.resolve("frames")

        val entries = FrameAssembler().assembleAll(
            sources = listOf(
                FrameChunk(index = 0, startFrame = 0, frameCount = 2) to chunk0,
                FrameChunk(index = 1, startFrame = 2, frameCount = 2) to chunk1,
            ),
            framesDir = dest,
        )

        assertEquals(listOf(0, 1, 2, 3), entries.map { it.frame })
        assertEquals(
            listOf("00000.png", "00001.png", "00002.png", "00003.png"),
            entries.map { it.name },
        )
        assertEquals(sha256Hex("zero".encodeToByteArray()), entries[0].sha256)
        assertEquals("three", Files.readString(dest.resolve("00003.png")))
        assertTrue(Files.isRegularFile(dest.resolve("index.json")))
    }

    @Test
    fun `count mismatch fails before writing`() {
        val chunk0 = temp.resolve("chunk-000-src")
        pngAt(chunk0, "a.png", "only")
        val dest = temp.resolve("frames")

        val error = assertFailsWith<IllegalStateException> {
            FrameAssembler().assembleAll(
                sources = listOf(FrameChunk(index = 0, startFrame = 0, frameCount = 2) to chunk0),
                framesDir = dest,
            )
        }

        assertTrue(error.message!!.contains("expected 2"), error.message)
        assertTrue(!Files.exists(dest.resolve("00000.png")))
    }

    @Test
    fun `overlapping chunk ranges are duplicates`() {
        val chunk0 = temp.resolve("chunk-000-src")
        val chunk1 = temp.resolve("chunk-001-src")
        pngAt(chunk0, "a.png", "zero")
        pngAt(chunk0, "b.png", "one")
        pngAt(chunk1, "c.png", "two")
        pngAt(chunk1, "d.png", "three")

        val error = assertFailsWith<IllegalStateException> {
            FrameAssembler().assembleAll(
                sources = listOf(
                    FrameChunk(index = 0, startFrame = 0, frameCount = 2) to chunk0,
                    FrameChunk(index = 1, startFrame = 1, frameCount = 2) to chunk1,
                ),
                framesDir = temp.resolve("frames"),
            )
        }

        assertTrue(error.message!!.contains("duplicate"), error.message)
    }
}
