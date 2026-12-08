package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.RenderVideoOutcome
import com.rotalex.videostudio.core.domain.Script
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * One end-to-end render request.
 */
data class RenderVideoRequest(
    val script: Script,
    val slug: String,
    val narrationWav: Path,
    val packageDir: Path,
    val chunkSize: Int = ChunkPlanner.DEFAULT_CHUNK_SIZE,
    val density: Int = 4,
    val size: String = "270x480",
    val themeAccount: String? = null,
)

/**
 * Runs the whole Phase 3 chain in order: frame plan, generated chunk
 * sources, fast-compose renders (sequential per chunk), assembly,
 * ffmpeg encode, and QA — writing every artifact under the package
 * directory, including `render_report.json`.
 */
class RenderVideoService(
    private val fastCompose: FastComposeRunner,
    private val encoder: FfmpegEncoder,
    private val qa: RenderQa,
    private val framePlanner: FramePlanner = FramePlanner(),
    private val chunkPlanner: ChunkPlanner = ChunkPlanner(),
    private val framesGenerator: FramesGenerator = FramesGenerator(),
    private val assembler: FrameAssembler = FrameAssembler(),
) {
    constructor(workspaceRoot: Path) : this(
        fastCompose = FastComposeRunner(workspaceRoot = workspaceRoot),
        encoder = FfmpegEncoder(),
        qa = RenderQa(),
    )

    fun renderVideo(req: RenderVideoRequest): RenderVideoOutcome {
        require(Files.isRegularFile(req.narrationWav)) {
            "Narration file not found: ${req.narrationWav}"
        }
        val plan = framePlanner.plan(req.script, slug = req.slug)
        val chunks = chunkPlanner.plan(plan.totalFrames, chunkSize = req.chunkSize)
        val framesDir = req.packageDir.resolve("frames")

        val resolvedThemeAccount = req.themeAccount ?: req.script.account
        val themeRoles = ThemeTokensLoader.paletteRoles(
            ThemeTokensLoader().loadBundled(resolvedThemeAccount),
        )
        val files = framesGenerator.generateAll(
            plan,
            chunks,
            account = req.script.account,
            themeAccount = resolvedThemeAccount,
            themeRoles = themeRoles,
        )
        for ((relativePath, content) in files) {
            val target = framesDir.resolve(relativePath)
            Files.createDirectories(target.parent)
            Files.writeString(target, content)
        }

        val sources = mutableListOf<Pair<com.rotalex.videostudio.core.domain.FrameChunk, Path>>()
        for (chunk in chunks) {
            val chunkDirName = String.format(Locale.ROOT, "chunk-%03d", chunk.index)
            val chunkDir = framesDir.resolve(chunkDirName)
            fastCompose.render(
                framesFile = chunkDir.resolve("Frames.kt"),
                outputDir = chunkDir,
                chunk = chunk,
                density = req.density,
                size = req.size,
            )
            sources += chunk to chunkDir
        }

        val assembled = assembler.assembleAll(sources, framesDir)
        val output = req.packageDir.resolve("render.mp4")
        val encode = encoder.encode(framesDir, req.narrationWav, output)
        val report = qa.verify(
            mp4 = output,
            narrationWav = req.narrationWav,
            expectedFrames = plan.totalFrames,
            slug = req.slug,
        )
        val reportJson = Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report)
        Files.writeString(req.packageDir.resolve("render_report.json"), reportJson + "\n")

        return RenderVideoOutcome(
            plan = plan,
            chunks = chunks,
            assembled = assembled,
            encode = encode,
            qa = report,
        )
    }
}
