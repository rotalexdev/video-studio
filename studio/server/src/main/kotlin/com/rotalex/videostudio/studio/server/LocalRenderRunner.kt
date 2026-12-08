package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.engine.render.ChunkPlanner
import com.rotalex.videostudio.core.engine.render.RenderVideoRequest
import com.rotalex.videostudio.core.engine.render.RenderVideoService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import java.nio.file.Path

/**
 * Production [RenderRunner]: reads the project script and runs the
 * Phase 3 pipeline ([RenderVideoService]) into the job package
 * directory, using the same draft/final defaults as `render video`.
 */
class LocalRenderRunner(
    private val workspaceRoot: Path,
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
        val outcome = RenderVideoService(workspaceRoot).renderVideo(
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
        if (!outcome.qa.gate) {
            throw IllegalStateException("render QA failed: ${outcome.qa.slug}")
        }
        onProgress(0.95, "collecting artifacts")
        return listOf("render.mp4", "render_report.json")
            .filter { Files.isRegularFile(packageDir.resolve(it)) }
    }
}
