package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.testing.test
import com.rotalex.videostudio.core.domain.BenchFingerprint
import com.rotalex.videostudio.core.domain.BenchPercentiles
import com.rotalex.videostudio.core.domain.RenderBenchReport
import com.rotalex.videostudio.core.domain.RenderBenchRun
import com.rotalex.videostudio.core.domain.RenderStageTiming
import com.rotalex.videostudio.core.engine.render.RenderBenchConfig
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BenchCommandsTest {
    @TempDir
    lateinit var temp: Path

    private var captured: RenderBenchConfig? = null

    private fun fakeReport() =
        RenderBenchReport(
            fingerprint =
                BenchFingerprint(
                    cpuModel = "Fake CPU",
                    ramBytes = 1024,
                    filesystem = "tmpfs",
                    kernel = "Linux test",
                    jdkVersion = "21",
                    fastComposeSha256 = "abc123",
                    ffmpegVersion = "ffmpeg version fake",
                    encoderThreads = "auto:8",
                    maxHeapBytes = 1024,
                    osName = "Linux",
                    osArch = "x86_64",
                ),
            protocol = "test protocol",
            density = 4,
            runs =
                listOf(
                    RenderBenchRun(
                        fixtureId = "W15",
                        fixtureHash = "fixturehash",
                        chunkSize = 120,
                        repetition = 1,
                        warmup = false,
                        wallMs = 100,
                        frames = 450,
                        durationS = 15.0,
                        fps = 4500.0,
                        rtf = 0.01,
                        stages = listOf(RenderStageTiming("plan", 1)),
                        chunks = emptyList(),
                        correctnessHash = "deadbeef",
                        diskBytes = 3960,
                        diskBytesPerFrame = 8.8,
                        writeAmplification = 2.0,
                    ),
                ),
            percentiles =
                listOf(
                    BenchPercentiles(
                        fixtureId = "W15",
                        chunkSize = 120,
                        samples = 20,
                        p50MsPerFrame = 0.2,
                        p95MsPerFrame = 0.3,
                    ),
                ),
        )

    private fun argPath(path: Path): String = path.toString().replace('\\', '/')

    private fun command(): RenderBenchCommand =
        RenderBenchCommand(
            workspaceRoot = { temp },
            benchRunner = { config ->
                captured = config
                fakeReport()
            },
        )

    @Test
    fun `render writes json and csv reports under out`() {
        val out = temp.resolve("bench-out")
        val result = command().test("--fixture W15 --chunk-size 120 --out ${argPath(out)}")

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("runs: 1"), result.stdout)
        val reportJson = out.resolve("render-bench.json")
        assertTrue(Files.isRegularFile(reportJson), "render-bench.json must exist")
        assertTrue(Files.readString(reportJson).contains("\"schemaVersion\": 1"))
        val csv = out.resolve("render-bench.csv")
        assertTrue(Files.isRegularFile(csv), "render-bench.csv must exist")
        assertTrue(Files.readString(csv).startsWith("fixture_id,fixture_hash"), "csv header")
        assertEquals(listOf("W15"), captured?.fixtures?.map { it.id })
        assertEquals(listOf(120), captured?.chunkSizes?.invoke("W15"))
    }

    @Test
    fun `protocol matrix defaults chunk sizes per fixture`() {
        val result = command().test("--out ${argPath(temp.resolve("bench-out"))}")

        assertEquals(0, result.statusCode)
        assertEquals(listOf("W5", "W15", "W45"), captured?.fixtures?.map { it.id })
        assertEquals(listOf(120), captured?.chunkSizes?.invoke("W5"))
        assertEquals(listOf(60, 120, 240), captured?.chunkSizes?.invoke("W15"))
        assertEquals(listOf(120), captured?.chunkSizes?.invoke("W45"))
    }

    @Test
    fun `write-baseline derives the committed baseline file`() {
        val baselinePath = temp.resolve("bench").resolve("render-baseline.json")
        val outArg = argPath(temp.resolve("bench-out"))
        val result =
            command().test(
                "--fixture W15 --chunk-size 120 --out $outArg --write-baseline ${argPath(baselinePath)}",
            )

        assertEquals(0, result.statusCode)
        assertTrue(Files.isRegularFile(baselinePath), "baseline must exist")
        val body = Files.readString(baselinePath)
        assertTrue(body.contains("\"generatedBy\": \"bench render CLI run\""), body)
        assertTrue(body.contains("\"medianWallMs\": 100.0"), body)
    }

    @Test
    fun `json flag prints the full report`() {
        val result = command().test("--json --out ${argPath(temp.resolve("bench-out"))}")

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("\"schemaVersion\": 1"), result.stdout)
        assertTrue(result.stdout.contains("\"correctnessHash\": \"deadbeef\""), result.stdout)
    }

    @Test
    fun `incorrect report still writes evidence and exits 1`() {
        val out = temp.resolve("bench-out")
        val incorrect =
            RenderBenchCommand(
                workspaceRoot = { temp },
                benchRunner = { fakeReport().copy(correct = false) },
            )
        val result = incorrect.test("--fixture W15 --chunk-size 120 --out ${argPath(out)}")

        assertEquals(1, result.statusCode)
        assertTrue(result.stdout.contains("correctness hash mismatch"), result.stdout)
        assertTrue(Files.isRegularFile(out.resolve("render-bench.json")), "evidence must be written")
    }

    @Test
    fun `parallelism level reaches the bench config`() {
        val result = command().test("--fixture W15 --parallelism 4 --out ${temp.resolve("bench-out")}")

        assertEquals(0, result.statusCode)
        assertEquals(4, captured?.parallelism)
    }

    @Test
    fun `unknown parallelism level exits 5`() {
        val result = command().test("--parallelism 3")

        assertEquals(5, result.statusCode)
        assertTrue(result.stdout.contains("Unknown parallelism"), result.stdout)
    }

    @Test
    fun `missing binaries fail explicit with exit 1`() {
        val failing =
            RenderBenchCommand(
                workspaceRoot = { temp },
                benchRunner = { throw IllegalStateException("bench requires a fast-compose binary") },
            )
        val result = failing.test("")

        assertEquals(1, result.statusCode)
        assertTrue(result.stdout.contains("bench requires a fast-compose binary"), result.stdout)
    }
}
