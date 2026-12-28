package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.RenderBenchReport
import com.rotalex.videostudio.core.engine.render.BenchFixtures
import com.rotalex.videostudio.core.engine.render.EncodePath
import com.rotalex.videostudio.core.engine.render.RenderBench
import com.rotalex.videostudio.core.engine.render.RenderBenchBaselineDeriver
import com.rotalex.videostudio.core.engine.render.RenderBenchConfig
import com.rotalex.videostudio.core.engine.render.RenderBenchCsv
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

private const val BENCH_EXIT_ERROR: Int = 5
private const val DEFAULT_DENSITY: Int = 4
private const val CHUNK_SMALL: Int = 60
private const val CHUNK_MEDIUM: Int = 120
private const val CHUNK_LARGE: Int = 240
private val FIXTURES: Set<String> = setOf("W5", "W15", "W45", "all")
private const val MAX_BENCH_PARALLELISM: Int = 4
private val PARALLELISM_LEVELS: Set<Int> = setOf(1, 2, MAX_BENCH_PARALLELISM)
private val ENCODE_PATHS: Map<String, EncodePath> =
    mapOf(
        "sequence" to EncodePath.SEQUENCE,
        "stream-rgba" to EncodePath.STREAM_RGBA,
        "stream-nv12" to EncodePath.STREAM_NV12,
        "segments" to EncodePath.SEGMENTS,
    )

class BenchCommand : CliktCommand(name = "bench") {
    override fun help(context: Context): String = "Benchmark harnesses: measured baselines per fingerprint."

    override fun run() = Unit
}

/**
 * `bench render` — runs the strict-engine Phase 2 render
 * benchmark: versioned fixtures over synthetic exact-duration
 * narration, protocol repetitions with ABBA chunk order,
 * correctness hash on every run. Writes `render-bench.json`
 * (schema-versioned) and the derived long CSV `render-bench.csv`
 * under `--out`. Missing fast-compose/ffmpeg binaries fail
 * explicit (exit 1), never a green skip.
 */
class RenderBenchCommand(
    private val workspaceRoot: () -> Path = { Workspace.detect().root },
    private val benchRunner: (RenderBenchConfig) -> RenderBenchReport = { config -> RenderBench().run(config) },
) : CliktCommand(name = "render") {
    override fun help(context: Context): String = "Benchmark the render pipeline; writes JSON and long CSV reports."

    private val fixture by option("--fixture").help("Fixture: W5, W15, W45 or all.").default("all")
    private val chunkSize by option("--chunk-size")
        .int()
        .help("Chunk size, or 0 for the protocol matrix.")
        .default(0)
    private val density by option("--density").int().help("Render density (baseline 4).").default(DEFAULT_DENSITY)
    private val parallelism by option("--parallelism").int().help("Chunk parallelism: 1, 2 or 4.").default(1)
    private val encodePath by option("--encode-path")
        .help("Encode path: sequence, stream-rgba, stream-nv12 or segments.")
        .default("sequence")
    private val out by option("--out").path().help("Report output directory.")
    private val writeBaseline by option("--write-baseline").path().help("Also write the derived baseline JSON here.")
    private val json by option("--json").flag()

    override fun run() {
        if (fixture !in FIXTURES) {
            echo("Unknown fixture: $fixture (expected W5, W15, W45 or all)")
            throw ProgramResult(BENCH_EXIT_ERROR)
        }
        if (parallelism !in PARALLELISM_LEVELS) {
            echo("Unknown parallelism: $parallelism (expected 1, 2 or 4)")
            throw ProgramResult(BENCH_EXIT_ERROR)
        }
        val resolvedEncodePath =
            ENCODE_PATHS[encodePath] ?: run {
                echo("Unknown encode path: $encodePath (expected sequence, stream-rgba, stream-nv12 or segments)")
                throw ProgramResult(BENCH_EXIT_ERROR)
            }
        val payload = workspaceRoot()
        val outDir = out ?: payload.resolve("bench-out")
        val config =
            RenderBenchConfig(
                fixtures = selectedFixtures(),
                chunkSizes = { fixtureId -> chunkSizesFor(fixtureId) },
                density = density,
                parallelism = parallelism,
                encodePath = resolvedEncodePath,
                workspaceRoot = payload,
                workDir = outDir.resolve("work"),
            )
        val report =
            try {
                benchRunner(config)
            } catch (error: IllegalStateException) {
                echo(error.message)
                throw ProgramResult(1)
            } catch (error: IllegalArgumentException) {
                echo(error.message)
                throw ProgramResult(BENCH_EXIT_ERROR)
            }
        writeReports(outDir, report)
        if (!report.correct) {
            echo("[error] correctness hash mismatch across repetitions of a fixture+chunk configuration")
            throw ProgramResult(1)
        }
        writeBaseline?.let { baselinePath ->
            val baseline = RenderBenchBaselineDeriver.derive(report, generatedBy = "bench render CLI run")
            Files.createDirectories(baselinePath.parent ?: Path.of("."))
            Files.writeString(baselinePath, prettyJson().encodeToString(baseline) + "\n")
            echo("[ok] baseline written: $baselinePath")
        }
        if (json) {
            echo(prettyJson().encodeToString(report))
        } else {
            echo("runs: ${report.runs.size} · configs: ${report.percentiles.size}")
            echo("[ok] report written: ${outDir.resolve("render-bench.json")} (+csv)")
        }
    }

    private fun selectedFixtures() =
        if (fixture == "all") {
            BenchFixtures.all()
        } else {
            listOf(BenchFixtures.fixture(fixture))
        }

    private fun chunkSizesFor(fixtureId: String): List<Int> =
        if (chunkSize != 0) {
            listOf(chunkSize)
        } else {
            when (fixtureId) {
                "W15" -> listOf(CHUNK_SMALL, CHUNK_MEDIUM, CHUNK_LARGE)
                else -> listOf(CHUNK_MEDIUM)
            }
        }

    private fun writeReports(
        outDir: Path,
        report: RenderBenchReport,
    ) {
        Files.createDirectories(outDir)
        Files.writeString(outDir.resolve("render-bench.json"), prettyJson().encodeToString(report) + "\n")
        Files.writeString(outDir.resolve("render-bench.csv"), RenderBenchCsv.render(report))
    }

    private fun prettyJson() =
        Json {
            prettyPrint = true
            encodeDefaults = true
        }
}
