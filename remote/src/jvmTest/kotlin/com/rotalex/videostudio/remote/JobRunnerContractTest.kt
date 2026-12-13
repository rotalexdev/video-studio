package com.rotalex.videostudio.remote

import app.cash.turbine.test
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Runner contract tests over a MockK ColabCli double: interactions
 * are verified with MockK, and monitor Flow sequences are asserted
 * with Turbine instead of collecting the whole flow to a list.
 */
class JobRunnerContractTest {
    @TempDir
    lateinit var temp: Path

    private fun seedInputs() {
        Files.createDirectories(temp.resolve("audio"))
        Files.writeString(temp.resolve("demo.yaml"), "style: test\n")
        Files.writeString(temp.resolve("audio/demo.wav"), "RIFFfake")
    }

    private val spec = JobSpec(
        id = "job-1",
        target = ExecutionTarget.Colab(ColabConfig(session = "demo")),
        command = listOf("video-studio", "render", "video", "demo.yaml"),
        inputs = listOf("demo.yaml", "audio/demo.wav"),
        outputs = listOf("out/**"),
        env = mapOf("TOKEN" to "x"),
        timeoutSeconds = 600,
        heartbeatIntervalMs = 50,
    )

    private fun defaultZip(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("render.mp4"))
            zip.write("fake-video".toByteArray())
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    private fun colabCli(
        heartbeat: String? = """{"ts":1,"state":"running"}""",
        execFails: Boolean = false,
        downloadBytes: ByteArray? = null,
    ): ColabCli {
        val cli = mockk<ColabCli>()
        every { cli.run(any()) } answers {
            val command = firstArg<List<String>>()
            if (execFails && command.firstOrNull() == "exec") 1 else 0
        }
        every { cli.upload(any(), any(), any()) } returns 0
        every { cli.download(any(), any()) } returns (downloadBytes ?: defaultZip())
        every { cli.readRemoteFile(any(), any()) } answers {
            val remotePath = secondArg<String>()
            if (remotePath.endsWith("heartbeat.json")) heartbeat else "fake log line"
        }
        every { cli.stop(any()) } returns 0
        return cli
    }

    @Test
    fun colabStateMachineHappyPath() {
        runTest {
            val cli = colabCli()
            seedInputs()
            val runner = ColabJobRunner(cli, workspaceRoot = temp, heartbeatIntervalMs = 20)

            val id = runner.submit(spec)
            assertEquals("job-1", id.value)
            runner.monitor(id).test {
                assertEquals("uploading", awaitItem().stateName)
                assertEquals("running", awaitItem().stateName)
                var event = awaitItem()
                assertEquals("heartbeat", event.stateName)
                while (event.stateName == "heartbeat") {
                    event = awaitItem()
                }
                assertEquals("downloading", event.stateName)
                assertEquals("done", awaitItem().stateName)
                awaitComplete()
            }

            verify(exactly = 1) { cli.run(listOf("new", "-s", "demo")) }
            verify(exactly = 1) { cli.run(listOf("exec", "-s", "demo", "-f", "bootstrap.sh")) }
            verify(exactly = 1) { cli.upload("demo", any(), "/content/bundle.zip") }
            verify(exactly = 1) { cli.stop("demo") }
            runner.close()
        }
    }

    @Test
    fun missingHeartbeatsGoStaleThenFail() {
        runTest {
            val cli = colabCli(heartbeat = null)
            seedInputs()
            val runner = ColabJobRunner(
                cli,
                workspaceRoot = temp,
                heartbeatIntervalMs = 20,
                staleAfterMisses = 2,
                maxPolls = 8,
            )

            val id = runner.submit(spec.copy(id = "job-2"))
            runner.monitor(id).test {
                val seen = mutableListOf<String>()
                while (true) {
                    val event = awaitItem()
                    seen += event.stateName
                    if (event is JobEvent.Failed) break
                }
                awaitComplete()
                assertTrue("stale" in seen, "events: $seen")
            }
            runner.close()
        }
    }

    @Test
    fun localRunnerExecutesAndCompletes() {
        runTest {
            val runner = LocalJobRunner(commandRunner = { _, _ -> 0 })
            val local = spec.copy(id = "job-local", target = ExecutionTarget.Local)
            val id = runner.submit(local)
            runner.monitor(id).test {
                assertEquals("running", awaitItem().stateName)
                assertEquals("done", awaitItem().stateName)
                awaitComplete()
            }
        }
    }

    @Test
    fun failedExecDownloadsDiagnostics() {
        runTest {
            val cli = colabCli(execFails = true)
            seedInputs()
            val runner = ColabJobRunner(cli, workspaceRoot = temp, heartbeatIntervalMs = 20)

            val id = runner.submit(spec.copy(id = "job-3"))
            runner.monitor(id).test {
                var event = awaitItem()
                while (event !is JobEvent.Failed) {
                    event = awaitItem()
                }
                awaitComplete()
            }
            verify(exactly = 1) { cli.download("demo", "diagnostics.zip") }
            runner.close()
        }
    }

    @Test
    fun downloadRejectsAnEntryOverTheSizeCap() {
        runBlocking {
            seedInputs()
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("huge.bin"))
                val chunk = ByteArray(1024 * 1024)
                var remaining = ColabJobRunner.MAX_ZIP_ENTRY_BYTES + 1
                while (remaining > 0) {
                    val count = minOf(remaining, chunk.size.toLong()).toInt()
                    zip.write(chunk, 0, count)
                    remaining -= count
                }
                zip.closeEntry()
            }
            val runner = ColabJobRunner(
                colabCli(downloadBytes = out.toByteArray()),
                workspaceRoot = temp,
                heartbeatIntervalMs = 20,
            )
            val id = runner.submit(spec.copy(id = "job-zip-size"))

            val error = assertFailsWith<IllegalArgumentException> {
                runner.download(id, temp.resolve("out-size"))
            }
            assertTrue(error.message.orEmpty().contains("too large"), "message: ${error.message}")
            runner.close()
        }
    }

    @Test
    fun downloadRejectsAZipWithTooManyEntries() {
        runBlocking {
            seedInputs()
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                repeat(ColabJobRunner.MAX_ZIP_ENTRIES + 1) { index ->
                    zip.putNextEntry(ZipEntry("f$index.txt"))
                    zip.write("x".toByteArray())
                    zip.closeEntry()
                }
            }
            val runner = ColabJobRunner(
                colabCli(downloadBytes = out.toByteArray()),
                workspaceRoot = temp,
                heartbeatIntervalMs = 20,
            )
            val id = runner.submit(spec.copy(id = "job-zip-entries"))

            val error = assertFailsWith<IllegalArgumentException> {
                runner.download(id, temp.resolve("out-entries"))
            }
            assertTrue(error.message.orEmpty().contains("too many"), "message: ${error.message}")
            runner.close()
        }
    }
}
