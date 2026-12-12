package com.rotalex.videostudio.remote

import kotlinx.coroutines.flow.Flow
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.toList
import org.junit.jupiter.api.io.TempDir
import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.Test

/**
 * Shared fake transport + assertions for runner state sequences.
 * The JVM suite drives ColabJobRunner through the same fakes.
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

    @Test
    fun colabStateMachineHappyPath() = runBlocking {
        val cli = FakeColabCli()
        seedInputs()
        val runner = ColabJobRunner(cli, workspaceRoot = temp, heartbeatIntervalMs = 20)

        val id = runner.submit(spec)
        val events = runner.monitor(id).toList()

        assertEquals("job-1", id.value)
        assertEquals(
            listOf("uploading", "running", "heartbeat", "downloading", "done"),
            events.map { it.stateName },
        )
        assertTrue(cli.commands.contains(listOf("new", "-s", "demo")), "commands: ${cli.commands}")
        assertTrue(
            cli.commands.contains(listOf("exec", "-s", "demo", "-f", "bootstrap.sh")),
            "commands: ${cli.commands}",
        )
        assertTrue(cli.commands.any { it.first() == "upload" }, "commands: ${cli.commands}")
        assertTrue(cli.commands.any { it.first() == "stop" }, "commands: ${cli.commands}")
    }

    @Test
    fun missingHeartbeatsGoStaleThenFail() = runBlocking {
        val cli = FakeColabCli(heartbeat = null)
        seedInputs()
        val runner = ColabJobRunner(
            cli,
            workspaceRoot = temp,
            heartbeatIntervalMs = 20,
            staleAfterMisses = 2,
            maxPolls = 8,
        )

        val id = runner.submit(spec.copy(id = "job-2"))
        val events = runner.monitor(id).toList()

        assertEquals("failed", events.last().stateName)
        assertTrue(events.any { it is JobEvent.Stale }, "events: $events")
    }

    @Test
    fun localRunnerExecutesAndCompletes() = runBlocking {
        val runner = LocalJobRunner(commandRunner = { _, _ -> 0 })
        val local = spec.copy(id = "job-local", target = ExecutionTarget.Local)
        val id = runner.submit(local)
        val events = runner.monitor(id).toList()
        assertEquals("done", events.lastOrNull()?.stateName, "events: $events")
    }

    @Test
    fun failedExecDownloadsDiagnostics() = runBlocking {
        val cli = FakeColabCli(execFails = true)
        seedInputs()
        val runner = ColabJobRunner(cli, workspaceRoot = temp, heartbeatIntervalMs = 20)

        val id = runner.submit(spec.copy(id = "job-3"))
        val events = runner.monitor(id).toList()

        assertEquals("failed", events.last().stateName)
        assertTrue(cli.commands.any { it.first() == "download" }, "commands: ${cli.commands}")
    }

    @Test
    fun downloadRejectsAnEntryOverTheSizeCap() = runBlocking {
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
            FakeColabCli(downloadBytes = out.toByteArray()),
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

    @Test
    fun downloadRejectsAZipWithTooManyEntries() = runBlocking {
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
            FakeColabCli(downloadBytes = out.toByteArray()),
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
