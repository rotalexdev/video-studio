package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.engine.render.ChunkPlanner
import com.rotalex.videostudio.core.engine.render.RenderSeams
import com.rotalex.videostudio.core.engine.render.RenderVideoRequest
import com.rotalex.videostudio.core.engine.render.RenderVideoService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CancellationException

/**
 * Production [RenderRunner]: reads the project script and runs the
 * Phase 3 pipeline ([RenderVideoService]) into the job package
 * directory, using the same draft/final defaults as `render video`.
 */
class LocalRenderRunner(
    private val workspaceRoot: Path,
    private val isCancelled: (RenderSpec) -> Boolean = { false },
) : RenderRunner {
    override fun run(
        spec: RenderSpec,
        packageDir: Path,
        onProgress: (Double, String) -> Unit,
    ): List<String> {
        onProgress(0.1, "reading script")
        val script = LegacyScriptReader().read(spec.script)
        Files.createDirectories(packageDir)
        onProgress(0.2, "rendering")
        val outcome =
            try {
                renderService(spec).renderVideo(
                    RenderVideoRequest(
                        script = script,
                        slug = spec.slug,
                        narrationWav = spec.narration,
                        packageDir = packageDir,
                        chunkSize = spec.chunkSize ?: ChunkPlanner.DEFAULT_CHUNK_SIZE,
                        density = spec.density ?: if (spec.draft) 3 else 4,
                        size = if (spec.draft) "240x427" else "270x480",
                        themeAccount = spec.themeAccount,
                        resume = false,
                    ),
                )
            } catch (error: CancellationException) {
                throw JobCancelledException(spec.jobId).also { it.initCause(error) }
            }
        if (!outcome.qa.gate) {
            throw IllegalStateException("render QA failed: ${outcome.qa.slug}")
        }
        onProgress(0.95, "collecting artifacts")
        return listOf("render.mp4", "render_report.json")
            .filter { Files.isRegularFile(packageDir.resolve(it)) }
    }

    /**
     * Production service wiring (strict-engine Phase 4): shared
     * content cache under the workspace, bounded chunk parallelism,
     * and the job-cancellation seam polling the owning job's state.
     */
    private fun renderService(spec: RenderSpec): RenderVideoService =
        RenderVideoService(
            workspaceRoot,
            RenderSeams(
                contentCacheDir = { workspaceRoot.resolve("cache").resolve("renders") },
                maxParallelChunks = { DEFAULT_MAX_PARALLEL_CHUNKS },
                cancellationRequested = { isCancelled(spec) },
            ),
        )

    private companion object {
        const val DEFAULT_MAX_PARALLEL_CHUNKS: Int = 4
    }
}
