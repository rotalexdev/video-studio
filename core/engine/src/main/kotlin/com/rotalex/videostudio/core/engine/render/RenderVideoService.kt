package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.FramePlan
import com.rotalex.videostudio.core.domain.RenderVideoOutcome
import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.Script
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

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
    val resume: Boolean = false,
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
        // Production validation (contract v2, §4.6): plan first, then
        // validate the whole script before any package/lock work.
        // Any ERROR fails loud with the full list; nothing is written.
        val planned = framePlanner.plan(req.script, slug = req.slug)
        val plannedScene = planned.toDomainScene(req.script, req.themeAccount)
        val issues = CardRegistry.validateSceneStructured(plannedScene) + zeroFrameIssues(req.script, planned.fps)
        val errors = issues.filter { it.severity == Severity.ERROR }
        require(errors.isEmpty()) {
            "Script validation failed:\n" + errors.joinToString("\n") { it.message }
        }
        val validationWarnings =
            issues
                .filter { it.severity == Severity.WARNING }
                .map { it.message }
        Files.createDirectories(req.packageDir)
        val lockPath = req.packageDir.resolve("render.lock")
        check(!Files.exists(lockPath)) {
            "Render already in progress (lock exists): $lockPath"
        }
        Files.writeString(lockPath, req.slug + "\n")
        try {
            val plan = planned
            val chunks = chunkPlanner.plan(plan.totalFrames, chunkSize = req.chunkSize)
            val framesDir = req.packageDir.resolve("frames")

            val resolvedThemeAccount =
                req.themeAccount ?: req.script.account
            val themeRoles =
                ThemeTokensLoader.paletteRoles(
                    ThemeTokensLoader().loadBundled(resolvedThemeAccount),
                )
            val files =
                framesGenerator.generateAll(
                    plan,
                    chunks,
                    account = req.script.account,
                    themeAccount = resolvedThemeAccount,
                    themeRoles = themeRoles,
                )
            val resumable = resumableChunks(files, chunks, framesDir, req.resume)
            for ((relativePath, content) in files) {
                val target = framesDir.resolve(relativePath)
                Files.createDirectories(target.parent)
                Files.writeString(target, content)
            }

            val cardSourcesDir = framesDir.resolve("sources")
            val sourceRoots =
                if (CardSources.extractTo(cardSourcesDir)) {
                    listOf(cardSourcesDir)
                } else {
                    emptyList()
                }
            val sources = mutableListOf<Pair<FrameChunk, Path>>()
            for (chunk in chunks) {
                val chunkDirName = String.format(Locale.ROOT, "chunk-%03d", chunk.index)
                val chunkDir = framesDir.resolve(chunkDirName)
                if (chunk.index !in resumable) {
                    fastCompose.render(
                        framesFile = chunkDir.resolve("Frames.kt"),
                        outputDir = chunkDir,
                        chunk = chunk,
                        density = req.density,
                        size = req.size,
                        sourceRoots = sourceRoots,
                    )
                }
                sources += chunk to chunkDir
            }

            val assembled = assembler.assembleAll(sources, framesDir)
            val output = req.packageDir.resolve("render.mp4")
            val encode = encoder.encode(framesDir, req.narrationWav, output)
            val (sizeWidth, sizeHeight) = parseSize(req.size)
            val report =
                qa
                    .verify(
                        mp4 = output,
                        narrationWav = req.narrationWav,
                        expectedFrames = plan.totalFrames,
                        slug = req.slug,
                        expectedWidth = sizeWidth * req.density,
                        expectedHeight = sizeHeight * req.density,
                    ).copy(warnings = validationWarnings)
            val reportJson =
                Json {
                    prettyPrint = true
                    encodeDefaults = true
                }.encodeToString(report)
            Files.writeString(req.packageDir.resolve("render_report.json"), reportJson + "\n")

            return RenderVideoOutcome(
                plan = plan,
                chunks = chunks,
                assembled = assembled,
                encode = encode,
                qa = report,
                warnings = validationWarnings,
            )
        } finally {
            Files.deleteIfExists(lockPath)
        }
    }

    /**
     * Chunks reusable on resume: generated `Frames.kt` content matches
     * the file already on disk and the PNG count is complete. Checked
     * before sources are rewritten; the assembler revalidates counts.
     */
    private fun resumableChunks(
        files: Map<String, String>,
        chunks: List<FrameChunk>,
        framesDir: Path,
        resume: Boolean,
    ): Set<Int> {
        if (!resume) return emptySet()
        val resumable = mutableSetOf<Int>()
        for (chunk in chunks) {
            val dirName = String.format(Locale.ROOT, "chunk-%03d", chunk.index)
            val chunkDir = framesDir.resolve(dirName)
            val existing = chunkDir.resolve("Frames.kt")
            val generated = files["$dirName/Frames.kt"]
            if (
                generated != null &&
                Files.isRegularFile(existing) &&
                Files.readString(existing) == generated &&
                pngCount(chunkDir) == chunk.frameCount
            ) {
                resumable += chunk.index
            }
        }
        return resumable
    }

    /**
     * Beats that plan to zero frames at the plan fps (duration
     * below one frame after rounding) are ERRORs naming the beat:
     * silently dropping their content is never acceptable
     * (fix-batch §4). Checked from the script, since a zero-frame
     * beat never appears in the planned scene validation reads.
     */
    private fun zeroFrameIssues(
        script: Script,
        fps: Int,
    ): List<ValidationIssue> {
        val counts = framePlanner.plannedBeatFrameCounts(script)
        return script.beats.mapIndexedNotNull { index, beat ->
            if ((counts.getOrElse(index) { 0 }) <= 0) {
                ValidationIssue(
                    beatId = beat.id,
                    message =
                        "cue ${beat.id}: beat '${beat.id}' plans to zero frames " +
                            "at $fps fps (too short to render); lengthen the beat or remove it",
                    severity = Severity.ERROR,
                )
            } else {
                null
            }
        }
    }

    private fun parseSize(size: String): Pair<Int, Int> {
        val parts = size.split('x')
        val width = parts.getOrNull(0)?.toIntOrNull()
        val height = parts.getOrNull(1)?.toIntOrNull()
        require(parts.size == 2 && width != null && height != null && width > 0 && height > 0) {
            "Invalid render size: $size (expected <width>x<height>)"
        }
        return width!! to height!!
    }

    private fun pngCount(dir: Path): Int =
        if (!Files.isDirectory(dir)) {
            0
        } else {
            Files.list(dir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".png") }
                    .count()
                    .toInt()
            }
        }

    /**
     * Domain scene view of a plan for validation: consecutive frame
     * runs become cues with original bounds and typed params.
     */
    private fun FramePlan.toDomainScene(
        script: Script,
        themeAccount: String?,
    ): Scene {
        val cues = mutableListOf<SceneCue>()
        for (frame in frames) {
            val open = cues.lastOrNull()
            val sameCue =
                open != null &&
                    open.beatId == frame.beatId &&
                    open.startFrame == frame.cueStartFrame
            if (!sameCue) {
                val cueStart =
                    if (frame.cueStartFrame >= 0) {
                        frame.cueStartFrame
                    } else {
                        frame.index
                    }
                val cueEnd =
                    if (frame.cueEndFrame >= 0) {
                        frame.cueEndFrame
                    } else {
                        frame.index
                    }
                cues +=
                    SceneCue(
                        beatId = frame.beatId,
                        onScreen = frame.onScreen,
                        onText = frame.onText,
                        stack = frame.stack,
                        startFrame = cueStart,
                        endFrame = cueEnd,
                        cardParams = frame.cardParams,
                        continuityKey = frame.continuityKey,
                    )
            } else if (open != null) {
                val lastIndex = cues.lastIndex
                val extendedEnd = if (frame.cueEndFrame >= 0) frame.cueEndFrame else frame.index
                cues[lastIndex] = open.copy(endFrame = maxOf(open.endFrame, extendedEnd))
            }
        }
        return Scene(
            slug = slug,
            account = script.account,
            themeAccount = themeAccount ?: script.account,
            cues = cues,
            fps = fps,
        )
    }
}
