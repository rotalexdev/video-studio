package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.BenchBaselineConfig
import com.rotalex.videostudio.core.domain.BenchChunkSample
import com.rotalex.videostudio.core.domain.BenchFingerprint
import com.rotalex.videostudio.core.domain.BenchPercentiles
import com.rotalex.videostudio.core.domain.RenderBenchBaseline
import com.rotalex.videostudio.core.domain.RenderBenchReport
import com.rotalex.videostudio.core.domain.RenderBenchRun
import com.rotalex.videostudio.core.domain.RenderVideoOutcome
import com.rotalex.videostudio.core.engine.audio.BinaryLocator
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import com.rotalex.videostudio.core.engine.audio.ProcessCommandRunner
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.ceil

/** One step of the bench protocol sequence for a fixture. */
data class BenchRunSpec(
    val chunkSize: Int,
    val repetition: Int,
    val warmup: Boolean,
)

/** Bench protocol configuration: which fixtures, which chunk sizes per fixture id, where to work. */
data class RenderBenchConfig(
    val fixtures: List<BenchFixture>,
    val chunkSizes: (String) -> List<Int>,
    val density: Int = 4,
    val workspaceRoot: Path,
    val workDir: Path,
    /** Chunk parallelism under measurement (Phase 4): 1, 2 or 4. */
    val parallelism: Int = 1,
    /** Encode path under measurement (Phase 5). */
    val encodePath: EncodePath = EncodePath.SEQUENCE,
)

private const val REPS_W45: Int = 3
private const val REPS_STD: Int = 5
private const val PERCENT_SCALE: Double = 100.0
private const val PERCENTILE_P50: Double = 50.0
private const val PERCENTILE_P95: Double = 95.0
private const val PERCENTILE_P99: Double = 99.0
private const val FFMPEG_VERSION_TIMEOUT_S: Long = 60

/** Measured repetitions per fixture id (warmup excluded): W45 costs 3, the rest 5. */
internal fun benchRepetitionsFor(id: String): Int = if (id == "W45") REPS_W45 else REPS_STD

/**
 * Protocol sequence: one warmup at the first chunk size, then
 * ABBA rounds across [chunkSizes] (forward, reverse, forward…)
 * so slow drift does not masquerade as a chunk-size effect.
 */
internal fun benchSequence(
    chunkSizes: List<Int>,
    repetitions: Int,
): List<BenchRunSpec> {
    require(chunkSizes.isNotEmpty()) { "bench needs at least one chunk size" }
    val specs = mutableListOf(BenchRunSpec(chunkSizes.first(), repetition = 0, warmup = true))
    for (round in 0 until repetitions) {
        val order = if (round % 2 == 0) chunkSizes else chunkSizes.reversed()
        for (chunkSize in order) {
            specs += BenchRunSpec(chunkSize, repetition = round + 1, warmup = false)
        }
    }
    return specs
}

/** Nearest-rank percentile of an ascending-sorted sample list. */
internal fun percentileNearestRank(
    sorted: List<Double>,
    percent: Double,
): Double {
    require(sorted.isNotEmpty()) { "percentile of empty samples" }
    val rank = ceil(percent / PERCENT_SCALE * sorted.size).toInt().coerceIn(1, sorted.size)
    return sorted[rank - 1]
}

/** Upper median (the `AudioBench` convention): element at `size / 2` after sorting. */
internal fun medianOf(values: List<Double>): Double {
    val sorted = values.sorted()
    return sorted[sorted.size / 2]
}

/**
 * Render benchmark harness (strict-engine Phase 2, `AudioBench`
 * pattern): runs [RenderVideoService] over the versioned
 * fixtures under the warmup/repetitions/ABBA protocol and
 * aggregates Phase 1 instrumentation into per-run metrics plus
 * per-configuration percentiles. Every repetition of a
 * fixture+chunk-size configuration must produce the identical
 * correctness hash (assembled-frame hashes); the report carries
 * the verdict (`correct`) and callers fail on it. Missing
 * binaries fail explicit before any rendering.
 */
class RenderBench(
    private val serviceProvider: (RenderBenchConfig) -> RenderVideoService = { config ->
        RenderVideoService(
            config.workspaceRoot,
            RenderSeams(
                maxParallelChunks = { config.parallelism },
                encodePath = { config.encodePath },
            ),
        )
    },
    private val ticker: () -> Long = { System.nanoTime() },
    private val rssPeakDuring: ((() -> Unit) -> Long?) = { block -> ProcessTreeMemory.measurePeak(block) },
    private val ffmpegBin: () -> Path? = {
        BinaryLocator.locate(
            "ffmpeg",
            configuredPath =
                System
                    .getenv("FFMPEG_BIN")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { Path.of(it) },
        )
    },
    private val commandRunner: CommandRunner = ProcessCommandRunner(FFMPEG_VERSION_TIMEOUT_S),
    private val fingerprintProvider: ((Path?, Path?) -> BenchFingerprint)? = null,
) {
    fun run(config: RenderBenchConfig): RenderBenchReport {
        val service = serviceProvider(config)
        val fastComposeBin = service.fastComposeBinary()
        check(fastComposeBin != null && Files.isRegularFile(fastComposeBin)) {
            "bench requires a fast-compose binary (FAST_COMPOSE_BIN, PATH or tools/fast-compose/bin/fast-compose)"
        }
        val ffmpeg = ffmpegBin()
        check(ffmpeg != null) { "bench requires an ffmpeg binary (PATH or FFMPEG_BIN)" }
        val fingerprint =
            fingerprintProvider?.invoke(fastComposeBin, ffmpeg)
                ?: BenchFingerprintCollector.collect(fastComposeBin, ffmpeg, commandRunner, config.workDir)
        Files.createDirectories(config.workDir)
        val runs = config.fixtures.flatMap { fixture -> runFixture(service, config, fixture) }
        return RenderBenchReport(
            fingerprint = fingerprint,
            protocol = protocolDescription(config),
            density = config.density,
            runs = runs,
            percentiles = computePercentiles(runs),
            correct = isCorrect(runs),
        )
    }

    private fun protocolDescription(config: RenderBenchConfig): String {
        val sizes =
            config.fixtures.joinToString(",") { fixture ->
                "${fixture.id}:${config.chunkSizes(fixture.id).joinToString("/")}"
            }
        return "warmup=1/fixture; repetitions=W5/W15:5,W45:3; ABBA chunk order; " +
            "chunkSizes=$sizes; density=${config.density}"
    }

    private fun runFixture(
        service: RenderVideoService,
        config: RenderBenchConfig,
        fixture: BenchFixture,
    ): List<RenderBenchRun> {
        val wav = config.workDir.resolve("${fixture.id}.wav")
        BenchFixtures.writeExactWav(wav, fixture.durationS)
        val sequence = benchSequence(config.chunkSizes(fixture.id), benchRepetitionsFor(fixture.id))
        return sequence.map { spec -> runOne(service, config, fixture, wav, spec) }
    }

    private fun runOne(
        service: RenderVideoService,
        config: RenderBenchConfig,
        fixture: BenchFixture,
        wav: Path,
        spec: BenchRunSpec,
    ): RenderBenchRun {
        val suffix = if (spec.warmup) "warmup" else "r${spec.repetition}"
        val packageDir = config.workDir.resolve("${fixture.id}-c${spec.chunkSize}-$suffix")
        var outcome: RenderVideoOutcome? = null
        val startNs = ticker()
        val peakRss =
            rssPeakDuring {
                outcome =
                    service.renderVideo(
                        RenderVideoRequest(
                            script = fixture.script,
                            slug = "bench-${fixture.id.lowercase()}",
                            narrationWav = wav,
                            packageDir = packageDir,
                            chunkSize = spec.chunkSize,
                            density = config.density,
                            resume = false,
                        ),
                    )
            }
        val wallMs = (ticker() - startNs) / NANOS_PER_MS
        val result = outcome ?: error("render produced no outcome")
        val instrumentation =
            result.qa.instrumentation ?: error("render produced no instrumentation")
        val diskBytes = diskBytesOf(packageDir)
        val mp4Bytes = runCatching { Files.size(packageDir.resolve("render.mp4")) }.getOrDefault(0L)
        return RenderBenchRun(
            fixtureId = fixture.id,
            fixtureHash = BenchFixtures.hash(fixture),
            chunkSize = spec.chunkSize,
            repetition = spec.repetition,
            warmup = spec.warmup,
            wallMs = wallMs,
            frames = result.plan.totalFrames,
            durationS = fixture.durationS,
            fps = result.plan.totalFrames / (wallMs / 1000.0),
            rtf = (wallMs / 1000.0) / fixture.durationS,
            stages = instrumentation.stages,
            chunks =
                instrumentation.chunks.map { timing ->
                    // pngCount is the executed unit's frame count (split halves included).
                    BenchChunkSample(
                        chunkIndex = timing.chunkIndex,
                        frameCount = timing.pngCount,
                        durationMs = timing.durationMs,
                        msPerFrame = timing.durationMs.toDouble() / timing.pngCount,
                        attempts = timing.attempts,
                        pngBytes = timing.pngBytes,
                    )
                },
            correctnessHash = correctnessHashOf(result),
            peakRssBytes = peakRss,
            diskBytes = diskBytes,
            diskBytesPerFrame = diskBytes.toDouble() / result.plan.totalFrames,
            writeAmplification = if (mp4Bytes > 0) diskBytes.toDouble() / mp4Bytes else 0.0,
        )
    }

    private fun correctnessHashOf(outcome: RenderVideoOutcome): String {
        val frames = outcome.assembled.sortedBy { it.frame }.joinToString("") { it.sha256 }
        return sha256Hex(frames.encodeToByteArray())
    }

    private fun diskBytesOf(packageDir: Path): Long {
        if (!Files.isDirectory(packageDir)) return 0
        return Files.walk(packageDir).use { stream ->
            stream.filter { Files.isRegularFile(it) }.mapToLong { Files.size(it) }.sum()
        }
    }

    /**
     * Correctness verdict per configuration: repetitions of the
     * same fixture+chunk-size must hash identically. Hashes may
     * legitimately differ across chunk sizes (chunk invariance
     * is proven at generated-source level, not pixel level), so
     * the baseline records one hash per configuration.
     */
    private fun isCorrect(runs: List<RenderBenchRun>): Boolean {
        val measured = runs.filter { !it.warmup }
        return measured
            .groupBy { it.fixtureId to it.chunkSize }
            .values
            .all { configRuns -> configRuns.map { it.correctnessHash }.distinct().size == 1 }
    }

    private fun computePercentiles(runs: List<RenderBenchRun>): List<BenchPercentiles> {
        val measured = runs.filter { !it.warmup }
        return measured
            .groupBy { it.fixtureId to it.chunkSize }
            .entries
            .sortedBy { it.key.first + it.key.second }
            .map { (key, configRuns) ->
                val samples = configRuns.flatMap { run -> run.chunks.map { it.msPerFrame } }.sorted()
                BenchPercentiles(
                    fixtureId = key.first,
                    chunkSize = key.second,
                    samples = samples.size,
                    p50MsPerFrame = percentileNearestRank(samples, PERCENTILE_P50),
                    p95MsPerFrame = percentileNearestRank(samples, PERCENTILE_P95),
                    p99MsPerFrame =
                        if (samples.size >= BenchPercentiles.MIN_SAMPLES_FOR_P99) {
                            percentileNearestRank(samples, PERCENTILE_P99)
                        } else {
                            null
                        },
                )
            }
    }

    private companion object {
        const val NANOS_PER_MS: Long = 1_000_000L
    }
}

/** Long-format CSV derivation of a bench report (one row per stage or chunk sample). */
object RenderBenchCsv {
    const val HEADER: String =
        "fixture_id,fixture_hash,chunk_size,repetition,warmup,kind,stage,chunk_index," +
            "duration_ms,ms_per_frame,attempts,png_bytes,cache_hit,wall_ms,fps,rtf," +
            "correctness_hash,peak_rss_bytes,disk_bytes_per_frame,write_amplification"

    fun render(report: RenderBenchReport): String {
        val lines = mutableListOf(HEADER)
        for (run in report.runs) {
            lines += run.stages.map { stageRow(run, it.stage, it.durationMs) }
            lines += run.chunks.map { chunkRow(run, it) }
        }
        return lines.joinToString("\n") + "\n"
    }

    private fun stageRow(
        run: RenderBenchRun,
        stage: String,
        durationMs: Long,
    ): String =
        listOf(
            run.fixtureId,
            run.fixtureHash,
            run.chunkSize.toString(),
            run.repetition.toString(),
            run.warmup.toString(),
            "stage",
            stage,
            "-1",
            durationMs.toString(),
            "",
            "",
            "",
            "",
            run.wallMs.toString(),
            format(run.fps),
            format(run.rtf),
            run.correctnessHash,
            run.peakRssBytes?.toString().orEmpty(),
            format(run.diskBytesPerFrame),
            format(run.writeAmplification),
        ).joinToString(",")

    private fun chunkRow(
        run: RenderBenchRun,
        chunk: BenchChunkSample,
    ): String =
        listOf(
            run.fixtureId,
            run.fixtureHash,
            run.chunkSize.toString(),
            run.repetition.toString(),
            run.warmup.toString(),
            "chunk",
            "",
            chunk.chunkIndex.toString(),
            chunk.durationMs.toString(),
            format(chunk.msPerFrame),
            chunk.attempts.toString(),
            chunk.pngBytes.toString(),
            "",
            run.wallMs.toString(),
            format(run.fps),
            format(run.rtf),
            run.correctnessHash,
            run.peakRssBytes?.toString().orEmpty(),
            format(run.diskBytesPerFrame),
            format(run.writeAmplification),
        ).joinToString(",")

    private fun format(value: Double): String = String.format(Locale.ROOT, "%.3f", value)
}

/**
 * Derives the committed baseline from one bench report: median
 * wall/fps/RTF per configuration over measured repetitions,
 * percentiles as reported, correctness hash (identical by the
 * harness gate), peak RSS as the worst measured repetition.
 */
object RenderBenchBaselineDeriver {
    fun derive(
        report: RenderBenchReport,
        generatedBy: String,
    ): RenderBenchBaseline {
        val measured = report.runs.filter { !it.warmup }
        val configs =
            measured
                .groupBy { it.fixtureId to it.chunkSize }
                .entries
                .sortedBy { it.key.first + it.key.second }
                .map { (key, runs) -> configOf(report, key, runs) }
        return RenderBenchBaseline(
            fingerprint = report.fingerprint,
            generatedBy = generatedBy,
            configs = configs,
        )
    }

    private fun configOf(
        report: RenderBenchReport,
        key: Pair<String, Int>,
        runs: List<RenderBenchRun>,
    ): BenchBaselineConfig {
        val percentiles =
            report.percentiles.single { it.fixtureId == key.first && it.chunkSize == key.second }
        return BenchBaselineConfig(
            fixtureId = key.first,
            chunkSize = key.second,
            repetitions = runs.size,
            medianWallMs = medianOf(runs.map { it.wallMs.toDouble() }),
            medianFps = medianOf(runs.map { it.fps }),
            medianRtf = medianOf(runs.map { it.rtf }),
            p50MsPerFrame = percentiles.p50MsPerFrame,
            p95MsPerFrame = percentiles.p95MsPerFrame,
            p99MsPerFrame = percentiles.p99MsPerFrame,
            correctnessHash = runs.first().correctnessHash,
            peakRssBytes = runs.mapNotNull { it.peakRssBytes }.maxOrNull(),
        )
    }
}
