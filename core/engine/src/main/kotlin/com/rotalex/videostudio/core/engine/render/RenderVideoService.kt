package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.FramePlan
import com.rotalex.videostudio.core.domain.RenderBinaryIdentity
import com.rotalex.videostudio.core.domain.RenderChunkTiming
import com.rotalex.videostudio.core.domain.RenderInstrumentation
import com.rotalex.videostudio.core.domain.RenderStageTiming
import com.rotalex.videostudio.core.domain.RenderVideoOutcome
import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.audio.WavAnalyzer
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import com.rotalex.videostudio.core.engine.script.ScriptValidator
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.abs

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

/** Planner/generator collaborators of [RenderVideoService], bundled to keep its constructor seam small. */
data class RenderPipelineParts(
    val framePlanner: FramePlanner = FramePlanner(),
    val chunkPlanner: ChunkPlanner = ChunkPlanner(),
    val framesGenerator: FramesGenerator = FramesGenerator(),
    val assembler: FrameAssembler = FrameAssembler(),
)

/**
 * Injectable seams of [RenderVideoService] (strict-engine Phase 1):
 * card-source identity, declared font directories and the lock
 * clock/pid probes. Production defaults read the classpath card
 * sources, the declared font dirs and the real process pid.
 */
data class RenderSeams(
    val cardSourcesHash: () -> String? = { CardSources.contentHash() },
    val fontDirs: List<Path> = defaultRenderFontDirs(),
    val lockPid: () -> Long = { ProcessHandle.current().pid() },
    val lockNowMs: () -> Long = { System.currentTimeMillis() },
    val pidAlive: (Long) -> Boolean = { pid -> ProcessHandle.of(pid).isPresent },
    /** Content-cache root provider (Phase 3); null disables the shared CAS. */
    val contentCacheDir: () -> Path? = { null },
    val cacheQuotaBytes: Long = ChunkContentCache.DEFAULT_QUOTA_BYTES,
    val engineVersion: () -> String = { ChunkCacheVersions.ENGINE },
    val presetAbiVersion: () -> Int = { ChunkCacheVersions.PRESET_ABI },
    val chunkSeed: () -> String = { ChunkCacheVersions.SEED },
    val encoderConfigLabel: () -> String? = { null },
)

private data class StageTimings(
    val planMs: Long,
    val generateMs: Long,
    val fastComposeMs: Long,
    val assembleMs: Long,
    val ffmpegMs: Long,
    val qaMs: Long,
)

private data class ChunkKeyContext(
    val key: String,
    val inputs: ChunkKeyInputs,
)

private data class ChunkRenderContext(
    val plan: FramePlan,
    val req: RenderVideoRequest,
    val themeSha: String,
    val sizeWidth: Int,
    val sizeHeight: Int,
    val sourceRoots: List<Path>,
)

private data class InstrumentationInputs(
    val timings: StageTimings,
    val chunkTimings: List<RenderChunkTiming>,
    val resumableCount: Int,
    val totalChunks: Int,
    val narrationDurationS: Double,
    val plannedDurationS: Double,
)

/**
 * Runs the whole Phase 3 chain in order: frame plan, generated chunk
 * sources, fast-compose renders (sequential per chunk), assembly,
 * ffmpeg encode, and QA — writing every artifact under the package
 * directory, including `render_report.json`.
 *
 * Strict-engine Phase 1 hardening: pre-render coverage and
 * narration-duration validation (no silent `-shortest` pairs), a
 * complete per-chunk resume key with recorded PNG hashes, chunk
 * directories cleaned before re-rendering, an atomic pid/age lock,
 * and versioned stage/chunk instrumentation in the QA report.
 */
class RenderVideoService(
    private val fastCompose: FastComposeRunner,
    private val encoder: FfmpegEncoder,
    private val qa: RenderQa,
    private val parts: RenderPipelineParts = RenderPipelineParts(),
    private val seams: RenderSeams = RenderSeams(),
) {
    constructor(workspaceRoot: Path) : this(
        fastCompose = FastComposeRunner(workspaceRoot = workspaceRoot),
        encoder = FfmpegEncoder(),
        qa = RenderQa(),
        seams = RenderSeams(contentCacheDir = { workspaceRoot.resolve("cache").resolve("renders") }),
    )

    private val contentCache: ChunkContentCache? by lazy {
        seams.contentCacheDir()?.let { ChunkContentCache(it, seams.cacheQuotaBytes) }
    }

    /** Resolved fast-compose binary (bench fingerprinting); null when none resolves. */
    fun fastComposeBinary(): Path? = fastCompose.resolveBinary()

    fun renderVideo(req: RenderVideoRequest): RenderVideoOutcome {
        val totalStart = System.nanoTime()
        require(Files.isRegularFile(req.narrationWav)) {
            "Narration file not found: ${req.narrationWav}"
        }
        val planStart = System.nanoTime()
        // Production validation (contract v2, §4.6): plan first, then
        // validate the whole script before any package/lock work.
        // Any ERROR fails loud with the full list; nothing is written.
        val planned = parts.framePlanner.plan(req.script, slug = req.slug)
        val plannedScene = planned.toDomainScene(req.script, req.themeAccount)
        val issues =
            CardRegistry.validateSceneStructured(plannedScene) +
                zeroFrameIssues(req.script, planned.fps)
        val errors = issues.filter { it.severity == Severity.ERROR }
        require(errors.isEmpty()) {
            "Script validation failed:\n" + errors.joinToString("\n") { it.message }
        }
        val validationWarnings =
            issues
                .filter { it.severity == Severity.WARNING }
                .map { it.message }
                .toMutableList()
        val (narrationDurationS, plannedDurationS) = validateNarration(req, planned)
        val planMs = elapsedMs(planStart)

        Files.createDirectories(req.packageDir)
        val lockPath = req.packageDir.resolve("render.lock")
        val acquisition =
            RenderLock.acquire(lockPath, req.slug, seams.lockPid(), seams.lockNowMs(), seams.pidAlive)
        acquisition.recoveredWarning?.let { validationWarnings += it }
        try {
            val generateStart = System.nanoTime()
            val plan = planned
            val chunks = parts.chunkPlanner.plan(plan.totalFrames, chunkSize = req.chunkSize)
            val framesDir = req.packageDir.resolve("frames")
            val (sizeWidth, sizeHeight) = parseSize(req.size)

            val resolvedThemeAccount =
                req.themeAccount ?: req.script.account
            val themeRoles =
                ThemeTokensLoader.paletteRoles(
                    ThemeTokensLoader().loadBundled(resolvedThemeAccount),
                )
            val files =
                parts.framesGenerator.generateAll(
                    plan,
                    chunks,
                    account = req.script.account,
                    themeAccount = resolvedThemeAccount,
                    themeRoles = themeRoles,
                )
            val themeSha =
                sha256Hex(
                    themeRoles.entries
                        .sortedBy { it.key }
                        .joinToString("\n") { "${it.key}=${it.value}" }
                        .encodeToByteArray(),
                )
            val factorsByChunk = chunkFactors(files, chunks, req, sizeWidth, sizeHeight)
            val resumable = resumableChunks(files, chunks, framesDir, req.resume, factorsByChunk)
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
            val generateMs = elapsedMs(generateStart)

            val sources = mutableListOf<Pair<FrameChunk, Path>>()
            val chunkTimings = mutableListOf<RenderChunkTiming>()
            val fastComposeStart = System.nanoTime()
            for (chunk in chunks) {
                val chunkDirName = String.format(Locale.ROOT, "chunk-%03d", chunk.index)
                val chunkDir = framesDir.resolve(chunkDirName)
                if (chunk.index in resumable) {
                    chunkTimings +=
                        RenderChunkTiming(
                            chunkIndex = chunk.index,
                            durationMs = 0,
                            attempts = 0,
                            pngCount = chunk.frameCount,
                            pngBytes = chunkPngBytes(chunkDir),
                            cacheHit = true,
                        )
                } else {
                    val context =
                        ChunkRenderContext(
                            plan = plan,
                            req = req,
                            themeSha = themeSha,
                            sizeWidth = sizeWidth,
                            sizeHeight = sizeHeight,
                            sourceRoots = sourceRoots,
                        )
                    chunkTimings +=
                        renderOrReuseChunk(context, chunk, chunkDir, factorsByChunk.getValue(chunk.index))
                }
                sources += chunk to chunkDir
            }
            val fastComposeMs = elapsedMs(fastComposeStart)

            val assembleStart = System.nanoTime()
            val assembled = parts.assembler.assembleAll(sources, framesDir)
            val assembleMs = elapsedMs(assembleStart)

            val output = req.packageDir.resolve("render.mp4")
            val ffmpegStart = System.nanoTime()
            val encode = encoder.encode(framesDir, req.narrationWav, output)
            val ffmpegMs = elapsedMs(ffmpegStart)

            val qaStart = System.nanoTime()
            val verified =
                qa
                    .verify(
                        mp4 = output,
                        narrationWav = req.narrationWav,
                        expectedFrames = plan.totalFrames,
                        slug = req.slug,
                        expectedWidth = sizeWidth * req.density,
                        expectedHeight = sizeHeight * req.density,
                    ).copy(warnings = validationWarnings)
            val qaMs = elapsedMs(qaStart)
            val instrumentation =
                buildInstrumentation(
                    totalStart = totalStart,
                    inputs =
                        InstrumentationInputs(
                            timings =
                                StageTimings(
                                    planMs = planMs,
                                    generateMs = generateMs,
                                    fastComposeMs = fastComposeMs,
                                    assembleMs = assembleMs,
                                    ffmpegMs = ffmpegMs,
                                    qaMs = qaMs,
                                ),
                            chunkTimings = chunkTimings,
                            resumableCount = resumable.size,
                            totalChunks = chunks.size,
                            narrationDurationS = narrationDurationS,
                            plannedDurationS = plannedDurationS,
                        ),
                )
            val report = verified.copy(instrumentation = instrumentation)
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
     * Renders one chunk or reuses it from the content cache
     * (Phase 3): pin, clean, materialize on a verified hit,
     * otherwise render, record Phase 1 metadata and store into
     * the CAS — all under the pin, always unpinned after.
     */
    private fun renderOrReuseChunk(
        context: ChunkRenderContext,
        chunk: FrameChunk,
        chunkDir: Path,
        factors: ResumeKeyFactors,
    ): RenderChunkTiming {
        val req = context.req
        val width = context.sizeWidth * req.density
        val height = context.sizeHeight * req.density
        val irSha = ChunkIrBuilder.sha256(ChunkIrBuilder.irFor(context.plan, chunk))
        val inputs =
            ChunkKeyInputs(
                irSha256 = irSha,
                themeSha256 = context.themeSha,
                cardSourcesSha256 = factors.cardSourcesSha256,
                binarySha256 = factors.binarySha256,
                fontsSha256 = factors.fontsSha256,
                width = width,
                height = height,
                fpsRational = "${context.plan.fps}/1",
                seed = seams.chunkSeed(),
                engineVersion = seams.engineVersion(),
                presetAbiVersion = seams.presetAbiVersion(),
                encoderConfig = seams.encoderConfigLabel(),
            )
        val key = ChunkKeys.compute(inputs)
        val cache = contentCache
        cache?.pin(key)
        try {
            ChunkResumeStore.cleanForRender(chunkDir)
            val hit = cache?.materialize(key, chunkDir, width, height)
            return if (hit != null) {
                writeResumeFromManifest(chunkDir, hit)
                RenderChunkTiming(
                    chunkIndex = chunk.index,
                    durationMs = 0,
                    attempts = 0,
                    pngCount = chunk.frameCount,
                    pngBytes = chunkPngBytes(chunkDir),
                    cacheHit = true,
                )
            } else {
                renderAndStore(context, chunk, chunkDir, factors, ChunkKeyContext(key, inputs))
            }
        } finally {
            cache?.unpin(key)
        }
    }

    private fun renderAndStore(
        context: ChunkRenderContext,
        chunk: FrameChunk,
        chunkDir: Path,
        factors: ResumeKeyFactors,
        keyContext: ChunkKeyContext,
    ): RenderChunkTiming {
        val req = context.req
        val chunkStart = System.nanoTime()
        val result =
            fastCompose.render(
                framesFile = chunkDir.resolve("Frames.kt"),
                outputDir = chunkDir,
                chunk = chunk,
                density = req.density,
                size = req.size,
                sourceRoots = context.sourceRoots,
            )
        val entries = ChunkResumeStore.pngEntries(chunkDir, result.files)
        writeChunkMetadata(chunkDir, factors, entries)
        contentCache?.put(chunkManifest(keyContext.key, keyContext.inputs, factors, entries), chunkDir)
        return RenderChunkTiming(
            chunkIndex = chunk.index,
            durationMs = elapsedMs(chunkStart),
            attempts = result.attempts,
            pngCount = result.pngCount,
            pngBytes = chunkPngBytes(chunkDir),
            cacheHit = false,
        )
    }

    /**
     * Complete resume-key factors per chunk (strict-engine Phase
     * 1): `Frames.kt` hash plus density/size geometry, card source
     * hash, fast-compose binary hash and declared font identity —
     * computed once per render and shared by every chunk.
     */
    private fun chunkFactors(
        files: Map<String, String>,
        chunks: List<FrameChunk>,
        req: RenderVideoRequest,
        sizeWidth: Int,
        sizeHeight: Int,
    ): Map<Int, ResumeKeyFactors> {
        val cardHash = seams.cardSourcesHash() ?: "none"
        val binaryHash = binarySha256(fastCompose.resolveBinary())
        val fontsHash = ChunkResumeStore.fontsSha256(seams.fontDirs)
        return chunks.associate { chunk ->
            val dirName = String.format(Locale.ROOT, "chunk-%03d", chunk.index)
            val generated = files[dirName + "/Frames.kt"]
            chunk.index to
                ResumeKeyFactors(
                    framesSha256 = sha256Hex(generated.orEmpty().encodeToByteArray()),
                    density = req.density,
                    size = req.size,
                    width = sizeWidth * req.density,
                    height = sizeHeight * req.density,
                    cardSourcesSha256 = cardHash,
                    binarySha256 = binaryHash,
                    fontsSha256 = fontsHash,
                )
        }
    }

    /**
     * Chunks reusable on resume: complete key factors match and
     * every recorded PNG still hashes correctly at the expected
     * dimensions (legacy directories without metadata fall back
     * to Frames.kt equality + count + dimensions). Checked
     * before sources are rewritten; the assembler revalidates.
     */
    private fun resumableChunks(
        files: Map<String, String>,
        chunks: List<FrameChunk>,
        framesDir: Path,
        resume: Boolean,
        factorsByChunk: Map<Int, ResumeKeyFactors>,
    ): Set<Int> {
        if (!resume) return emptySet()
        return chunks
            .filter { chunk ->
                val dirName = String.format(Locale.ROOT, "chunk-%03d", chunk.index)
                ChunkResumeStore.isResumable(
                    dir = framesDir.resolve(dirName),
                    generatedFrames = files["$dirName/Frames.kt"],
                    factors = factorsByChunk.getValue(chunk.index),
                    frameCount = chunk.frameCount,
                )
            }.map { it.index }
            .toSet()
    }

    private fun buildInstrumentation(
        totalStart: Long,
        inputs: InstrumentationInputs,
    ): RenderInstrumentation {
        val timings = inputs.timings
        val stages =
            listOf(
                RenderStageTiming("plan", timings.planMs),
                RenderStageTiming("generate", timings.generateMs),
                RenderStageTiming("fastCompose", timings.fastComposeMs),
                RenderStageTiming("assemble", timings.assembleMs),
                RenderStageTiming("ffmpeg", timings.ffmpegMs),
                RenderStageTiming("qa", timings.qaMs),
            )
        return RenderInstrumentation(
            totalMs = elapsedMs(totalStart),
            stages = stages,
            chunks = inputs.chunkTimings,
            binaries =
                listOf(
                    binaryIdentity("fast-compose", fastCompose.resolveBinary()),
                    binaryIdentity("ffmpeg", encoder.binaryPath()),
                ),
            cacheHits = inputs.resumableCount,
            cacheMisses = inputs.totalChunks - inputs.resumableCount,
            narrationDurationS = inputs.narrationDurationS,
            plannedDurationS = inputs.plannedDurationS,
            audioDeltaS = abs(inputs.narrationDurationS - inputs.plannedDurationS),
        )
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
        val counts = parts.framePlanner.plannedBeatFrameCounts(script)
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

/** Pre-render narration/planned tolerance; mirrors the QA audio-duration threshold. */
private const val AUDIO_TOLERANCE_S: Double = 0.2

private const val NANOS_PER_MS: Long = 1_000_000L

private fun elapsedMs(startNs: Long): Long = (System.nanoTime() - startNs) / NANOS_PER_MS

private fun formatSeconds(value: Double): String = String.format(Locale.ROOT, "%.3fs", value)

/**
 * Declared font directories for the resume key: `FAST_COMPOSE_FONTS`
 * when set, plus the user font dirs. Empty/absent dirs hash as
 * `none` — system fonts are not scanned wholesale (Phase 6 pins
 * bundled fonts instead).
 */
internal fun defaultRenderFontDirs(): List<Path> {
    val dirs = mutableListOf<Path>()
    System
        .getenv("FAST_COMPOSE_FONTS")
        ?.takeIf { it.isNotBlank() }
        ?.let { dirs.add(Path.of(it)) }
    val home = System.getProperty("user.home")?.takeIf { it.isNotBlank() }
    if (home != null) {
        dirs.add(Path.of(home, ".fonts"))
        dirs.add(Path.of(home, ".local", "share", "fonts"))
    }
    return dirs
}

/**
 * Pre-render audio validation (strict-engine Phase 1): temporal
 * coverage must hold and the narration WAV must match the
 * planned duration within the QA audio-duration tolerance —
 * before any expensive rendering, never discovered by silent
 * truncation at encode time.
 */
private fun validateNarration(
    req: RenderVideoRequest,
    planned: FramePlan,
): Pair<Double, Double> {
    val coverage =
        ScriptValidator()
            .validate(req.script)
            .checks
            .firstOrNull { it.id == "cobertura" }
    require(coverage?.ok == true) {
        "Temporal coverage validation failed: " +
            (coverage?.detail ?: "no coverage check for style '${req.script.style}'")
    }
    val narrationDurationS =
        try {
            WavAnalyzer().analyze(req.narrationWav).durationS
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException(
                "Narration WAV unreadable: ${req.narrationWav} (${error.message})",
                error,
            )
        }
    val plannedDurationS = planned.totalFrames.toDouble() / planned.fps
    val deltaS = abs(narrationDurationS - plannedDurationS)
    require(deltaS <= AUDIO_TOLERANCE_S) {
        "Narration duration ${formatSeconds(narrationDurationS)} does not match planned " +
            "duration ${formatSeconds(plannedDurationS)} (tolerance ${AUDIO_TOLERANCE_S}s); " +
            "re-synthesize the narration for this script before rendering"
    }
    return narrationDurationS to plannedDurationS
}

private fun writeChunkMetadata(
    chunkDir: Path,
    factors: ResumeKeyFactors,
    pngs: List<ResumePngEntry>,
) {
    ChunkResumeStore.write(
        chunkDir,
        ChunkResumeMetadata(
            framesSha256 = factors.framesSha256,
            density = factors.density,
            size = factors.size,
            width = factors.width,
            height = factors.height,
            cardSourcesSha256 = factors.cardSourcesSha256,
            binarySha256 = factors.binarySha256,
            fontsSha256 = factors.fontsSha256,
            pngs = pngs,
        ),
    )
}

/** Rebuilds package-local Phase 1 resume metadata from a verified CAS manifest. */
private fun writeResumeFromManifest(
    chunkDir: Path,
    manifest: ChunkCacheManifest,
) {
    ChunkResumeStore.write(
        chunkDir,
        ChunkResumeMetadata(
            framesSha256 = manifest.framesSha256,
            density = manifest.density,
            size = manifest.size,
            width = manifest.width,
            height = manifest.height,
            cardSourcesSha256 = manifest.cardSourcesSha256,
            binarySha256 = manifest.binarySha256,
            fontsSha256 = manifest.fontsSha256,
            pngs = manifest.pngs,
        ),
    )
}

private fun chunkPngBytes(chunkDir: Path): Long = ChunkResumeStore.pngFiles(chunkDir).sumOf { Files.size(it) }

private fun binarySha256(path: Path?): String =
    if (path != null && Files.isRegularFile(path)) {
        sha256Hex(Files.readAllBytes(path))
    } else {
        "missing:$path"
    }

private fun binaryIdentity(
    name: String,
    path: Path?,
): RenderBinaryIdentity =
    RenderBinaryIdentity(
        name = name,
        path = path?.toString() ?: "unresolved",
        sha256 =
            if (path != null && Files.isRegularFile(path)) {
                sha256Hex(Files.readAllBytes(path))
            } else {
                null
            },
    )
