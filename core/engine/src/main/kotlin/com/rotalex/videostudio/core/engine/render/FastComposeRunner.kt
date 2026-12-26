package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.AssembledFrame
import com.rotalex.videostudio.core.domain.FastComposeResult
import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.FrameIndex
import com.rotalex.videostudio.core.engine.audio.BinaryLocator
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import com.rotalex.videostudio.core.engine.audio.ProcessCommandRunner
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Runs one chunk through the fast-compose binary and validates its
 * output: exit code, parseable JSON, PNG count, and dimensions.
 *
 * Binary resolution order: `FAST_COMPOSE_BIN`, then `fast-compose` on
 * PATH, then `tools/fast-compose/bin/fast-compose` under the workspace
 * root. Every attempt's output is logged to
 * `<outputDir>/fast-compose.log`.
 */
class FastComposeRunner(
    private val workspaceRoot: Path = Path.of("").toAbsolutePath(),
    private val envFastComposeBin: String? = System.getenv("FAST_COMPOSE_BIN"),
    private val pathEntries: List<Path> = BinaryLocator.defaultPathEntries(),
    runner: CommandRunner? = null,
    timeoutSeconds: Long = 600,
    private val maxAttempts: Int = 2,
) {
    private val commandRunner: CommandRunner = runner ?: ProcessCommandRunner(timeoutSeconds)

    fun resolveBinary(): Path? {
        if (envFastComposeBin != null) {
            return Path.of(envFastComposeBin)
        }
        BinaryLocator.locate("fast-compose", pathEntries = pathEntries)?.let { return it }
        val toolsBin =
            workspaceRoot
                .resolve("tools")
                .resolve("fast-compose")
                .resolve("bin")
                .resolve("fast-compose")
        if (toolsBin.isExecutableFile()) return toolsBin
        val toolsExe =
            workspaceRoot
                .resolve("tools")
                .resolve("fast-compose")
                .resolve("bin")
                .resolve("fast-compose.exe")
        return toolsExe.takeIf { it.isExecutableFile() }
    }

    fun render(
        framesFile: Path,
        outputDir: Path,
        chunk: FrameChunk,
        density: Int = 4,
        size: String = "270x480",
        sourceRoots: List<Path> = emptyList(),
    ): FastComposeResult {
        require(Files.isRegularFile(framesFile)) { "Frames file not found: $framesFile" }
        val binary =
            resolveBinary()
                ?: throw IllegalStateException(
                    "fast-compose binary not found on PATH, FAST_COMPOSE_BIN, " +
                        "or tools/fast-compose/bin/fast-compose",
                )
        Files.createDirectories(outputDir)
        val command =
            listOf(
                binary.toString(),
                "render",
                framesFile.toString(),
                "-o",
                outputDir.toString(),
                "--density",
                density.toString(),
                "--size",
                size,
                "--wait",
                "0",
                "--no-progress",
            ) + sourceRoots.flatMap { listOf("--source-root", it.toString()) } + listOf("--json")
        val (expectedWidth, expectedHeight) = expectedDimensions(size, density)

        var lastFailure: IllegalStateException? = null
        var attempts = 0
        repeat(maxAttempts.coerceAtLeast(1)) {
            attempts++
            val outcome = commandRunner.run(command)
            Files.writeString(
                outputDir.resolve("fast-compose.log"),
                outcome.stdout + outcome.stderr,
            )
            if (outcome.exitCode != 0) {
                val detail = outcome.stderr.ifBlank { outcome.stdout }.trim()
                lastFailure =
                    IllegalStateException(
                        "fast-compose render failed (exit ${outcome.exitCode}): ${detail.take(200)}",
                    )
                return@repeat
            }
            try {
                Json.parseToJsonElement(outcome.stdout)
            } catch (error: SerializationException) {
                throw IllegalStateException("fast-compose render failed: unreadable JSON output")
            }
            val pngs = pngFiles(outputDir)
            if (pngs.size != chunk.frameCount) {
                throw IllegalStateException(
                    "fast-compose render produced ${pngs.size} PNGs, expected ${chunk.frameCount}",
                )
            }
            for (png in pngs) {
                val (width, height) = pngSize(png)
                if (width != expectedWidth || height != expectedHeight) {
                    throw IllegalStateException(
                        "fast-compose render produced ${png.fileName} at ${width}x$height, " +
                            "expected ${expectedWidth}x$expectedHeight",
                    )
                }
            }
            return FastComposeResult(
                chunkIndex = chunk.index,
                outputDir = outputDir.toString(),
                pngCount = pngs.size,
                width = expectedWidth,
                height = expectedHeight,
                files = pngs.map { it.fileName.toString() },
                attempts = attempts,
            )
        }
        throw lastFailure ?: IllegalStateException("fast-compose render failed")
    }

    private fun pngFiles(dir: Path): List<Path> {
        if (!Files.isDirectory(dir)) return emptyList()
        return Files.list(dir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".png") }
                .sorted()
                .toList()
        }
    }

    private fun pngSize(path: Path): Pair<Int, Int> {
        val bytes = Files.readAllBytes(path)
        val signature = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        if (bytes.size < 24 ||
            !signature.indices.all { bytes[it] == signature[it] } ||
            String(bytes, 12, 4, Charsets.US_ASCII) != "IHDR"
        ) {
            throw IllegalStateException("invalid PNG: ${path.fileName}")
        }

        fun beInt(offset: Int): Int =
            ((bytes[offset].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)
        return beInt(16) to beInt(20)
    }

    private fun expectedDimensions(
        size: String,
        density: Int,
    ): Pair<Int, Int> {
        val parts = size.split("x")
        require(parts.size == 2) { "Invalid size: $size (expected WxH)" }
        val width = parts[0].toIntOrNull()
        val height = parts[1].toIntOrNull()
        require(width != null && height != null) { "Invalid size: $size (expected WxH)" }
        return (width * density) to (height * density)
    }

    private fun Path.isExecutableFile(): Boolean = Files.isRegularFile(this) && Files.isExecutable(this)
}

/**
 * Assembles rendered chunk PNGs into the continuous `frames/` layout.
 *
 * Counts, frame-range uniqueness, and contiguity are all validated
 * before anything is written; each frame is then copied to
 * `%05d.png`, hashed, and recorded in `frames/index.json`.
 */
class FrameAssembler {
    fun assembleAll(
        sources: List<Pair<FrameChunk, Path>>,
        framesDir: Path,
    ): List<AssembledFrame> {
        val planned = linkedMapOf<Int, Path>()
        for ((chunk, dir) in sources) {
            val pngs =
                if (Files.isDirectory(dir)) {
                    Files.list(dir).use { stream ->
                        stream
                            .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".png") }
                            .sorted()
                            .toList()
                    }
                } else {
                    emptyList()
                }
            if (pngs.size != chunk.frameCount) {
                throw IllegalStateException(
                    "chunk ${chunk.index}: expected ${chunk.frameCount} PNGs, found ${pngs.size} in $dir",
                )
            }
            pngs.forEachIndexed { offset, file ->
                val frame = chunk.startFrame + offset
                if (planned.put(frame, file) != null) {
                    throw IllegalStateException("duplicate frame $frame from chunk ${chunk.index}")
                }
            }
        }

        val sortedFrames = planned.keys.sorted()
        if (sortedFrames.isNotEmpty()) {
            val expected = sortedFrames.first()
            for ((position, frame) in sortedFrames.withIndex()) {
                if (frame != expected + position) {
                    throw IllegalStateException("missing frame ${expected + position}")
                }
            }
        }

        Files.createDirectories(framesDir)
        val entries =
            sortedFrames.map { frame ->
                val source = planned.getValue(frame)
                val bytes = Files.readAllBytes(source)
                val name = String.format(Locale.ROOT, "%05d.png", frame)
                Files.write(framesDir.resolve(name), bytes)
                AssembledFrame(frame = frame, name = name, sha256 = sha256Hex(bytes))
            }
        return writeIndex(entries, framesDir)
    }

    /**
     * Assembles one chunk into the continuous layout (Phase 4
     * parallel path): validates its PNG count, copies each frame
     * to `%05d.png` by global frame index, and returns entries
     * without writing the index (see [writeIndex]).
     */
    fun assembleChunk(
        chunk: FrameChunk,
        dir: Path,
        framesDir: Path,
    ): List<AssembledFrame> {
        val pngs =
            if (Files.isDirectory(dir)) {
                Files.list(dir).use { stream ->
                    stream
                        .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".png") }
                        .sorted()
                        .toList()
                }
            } else {
                emptyList()
            }
        if (pngs.size != chunk.frameCount) {
            throw IllegalStateException(
                "chunk ${chunk.index}: expected ${chunk.frameCount} PNGs, found ${pngs.size} in $dir",
            )
        }
        Files.createDirectories(framesDir)
        return pngs.mapIndexed { offset, file ->
            val frame = chunk.startFrame + offset
            val bytes = Files.readAllBytes(file)
            val name = String.format(Locale.ROOT, "%05d.png", frame)
            Files.write(framesDir.resolve(name), bytes)
            AssembledFrame(frame = frame, name = name, sha256 = sha256Hex(bytes))
        }
    }

    /**
     * Validates the full assembled set (unique, contiguous frames),
     * writes `frames/index.json`, and returns entries sorted by frame.
     */
    fun writeIndex(
        entries: List<AssembledFrame>,
        framesDir: Path,
    ): List<AssembledFrame> {
        val sorted = entries.sortedBy { it.frame }
        if (sorted.isNotEmpty()) {
            val expected = sorted.first().frame
            for ((position, entry) in sorted.withIndex()) {
                if (entry.frame != expected + position) {
                    throw IllegalStateException("missing frame ${expected + position}")
                }
            }
        }
        Files.createDirectories(framesDir)
        val indexJson =
            Json {
                prettyPrint = true
                encodeDefaults = true
            }.encodeToString(FrameIndex(sorted))
        Files.writeString(framesDir.resolve("index.json"), indexJson + "\n")
        return sorted
    }
}
