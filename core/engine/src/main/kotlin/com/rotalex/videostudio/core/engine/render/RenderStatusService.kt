package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.FrameIndex
import com.rotalex.videostudio.core.domain.RenderChunkStatus
import com.rotalex.videostudio.core.domain.RenderQaReport
import com.rotalex.videostudio.core.domain.RenderStatus
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * Read-only derivation of a render package's state from its artifacts:
 * chunk `Frames.kt`/PNGs under `frames/`, the assembled
 * `frames/index.json`, `render.mp4`, and `render_report.json`.
 *
 * State precedence: a parseable QA report decides `passed`/`failed`
 * by its gate; otherwise `encoded` (MP4 present), `assembled` (index
 * present), `rendering` (any chunk PNG), `planned` (any `Frames.kt`),
 * else `empty`. A malformed report surfaces as `reportError` and
 * never masks the other artifacts.
 */
class RenderStatusService {

    fun status(packageDir: Path): RenderStatus {
        require(Files.isDirectory(packageDir)) {
            "Render package not found: $packageDir"
        }
        val framesDir = packageDir.resolve("frames")
        val chunks = chunkStatuses(framesDir)

        val indexFile = framesDir.resolve("index.json")
        val indexPresent = Files.isRegularFile(indexFile)
        val assembledFrames = if (indexPresent) {
            try {
                Json { ignoreUnknownKeys = true }
                    .decodeFromString<FrameIndex>(Files.readString(indexFile))
                    .frames
                    .size
            } catch (error: Exception) {
                null
            }
        } else {
            null
        }

        val mp4 = packageDir.resolve("render.mp4")
        val hasMp4 = Files.isRegularFile(mp4)

        val reportFile = packageDir.resolve("render_report.json")
        var report: RenderQaReport? = null
        var reportError: String? = null
        if (Files.isRegularFile(reportFile)) {
            try {
                report = Json { ignoreUnknownKeys = true }
                    .decodeFromString<RenderQaReport>(Files.readString(reportFile))
            } catch (error: Exception) {
                reportError = error.message ?: error.javaClass.simpleName
            }
        }

        val state = when {
            report != null -> if (report.gate) "passed" else "failed"
            hasMp4 -> "encoded"
            indexPresent -> "assembled"
            chunks.any { it.pngCount > 0 } -> "rendering"
            chunks.any { it.framesFile } -> "planned"
            else -> "empty"
        }

        return RenderStatus(
            packageDir = packageDir.toString(),
            state = state,
            chunks = chunks,
            assembledFrames = assembledFrames,
            hasMp4 = hasMp4,
            mp4Bytes = if (hasMp4) Files.size(mp4) else 0L,
            report = report,
            reportError = reportError,
        )
    }

    private fun chunkStatuses(framesDir: Path): List<RenderChunkStatus> {
        if (!Files.isDirectory(framesDir)) return emptyList()
        val chunkName = Regex("""chunk-\d+""")
        return Files.list(framesDir).use { stream ->
            stream
                .filter { Files.isDirectory(it) && chunkName.matches(it.fileName.toString()) }
                .sorted()
                .map { chunkDir ->
                    RenderChunkStatus(
                        chunk = chunkDir.fileName.toString(),
                        framesFile = Files.isRegularFile(chunkDir.resolve("Frames.kt")),
                        pngCount = pngCount(chunkDir),
                    )
                }
                .toList()
        }
    }

    private fun pngCount(chunkDir: Path): Int = Files.list(chunkDir).use { stream ->
        stream
            .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".png") }
            .count()
            .toInt()
    }
}
