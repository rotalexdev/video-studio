package com.rotalex.videostudio.cli

import com.rotalex.videostudio.remote.ProcessColabCli
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ProcessColabCliTest {

    @TempDir
    lateinit var temp: Path

    private fun isWindows(): Boolean =
        System.getProperty("os.name").lowercase().contains("windows")

    private fun writeStub(dir: Path): Path {
        val log = dir.resolve("calls.log")
        val script = if (isWindows()) {
            dir.resolve("colab.cmd").apply {
                Files.writeString(
                    this,
                    """
                    @echo off
                    echo %*>>"${log.toString().replace('\\', '/')}"
                    if "%~1"=="exec" if "%~5"=="cat" (
                      echo {"ts":1,"state":"running"}
                      exit /b 0
                    )
                    if "%~1"=="download" (
                      echo fake-out > "%~5"
                      exit /b 0
                    )
                    exit /b 0
                    """.trimIndent() + "\n",
                )
            }
        } else {
            dir.resolve("colab").apply {
                Files.writeString(
                    this,
                    """
                    #!/bin/sh
                    echo "$@" >> "${log}"
                    if [ "${'$'}1" = "exec" ]; then
                      for a in "${'$'}@"; do
                        if [ "${'$'}a" = "cat" ]; then
                          echo '{"ts":1,"state":"running"}'
                          exit 0
                        fi
                      done
                    fi
                    if [ "${'$'}1" = "download" ]; then
                      for last in "${'$'}@"; do :; done
                      printf 'fake-out' > "${'$'}last"
                      exit 0
                    fi
                    exit 0
                    """.trimIndent() + "\n",
                )
                toFile().setExecutable(true)
            }
        }
        return script
    }

    @Test
    fun transportDrivesTheStubBinary() {
        assumeTrue(!isWindows() || true)
        val stub = writeStub(temp)
        val cli = ProcessColabCli(binary = stub.toString())
        val log = temp.resolve("calls.log")

        assertEquals(0, cli.run(listOf("new", "-s", "demo", "--gpu", "T4")))
        assertEquals(0, cli.upload("demo", "zip-bytes".toByteArray(), "/content/bundle.zip"))
        assertEquals(0, cli.run(listOf("exec", "-s", "demo", "-f", "bootstrap.sh")))
        val heartbeat = cli.readRemoteFile("demo", "/content/job/heartbeat.json")
        val downloaded = cli.download("demo", "out.zip")

        assertTrue(heartbeat.orEmpty().contains("running"), "heartbeat: $heartbeat")
        assertEquals("fake-out", downloaded.decodeToString().trim())
        assertEquals(0, cli.stop("demo"))

        val calls = Files.readString(log)
        assertTrue(calls.contains("new -s demo --gpu T4"), calls)
        assertTrue(calls.contains("upload -s demo"), calls)
        assertTrue(calls.contains("exec -s demo"), calls)
        assertTrue(calls.contains("stop -s demo"), calls)
    }

    @Test
    fun missingBinaryFailsCleanly() {
        val cli = ProcessColabCli(binary = temp.resolve("no-such-colab").toString())
        assertEquals(127, cli.run(listOf("new", "-s", "demo")))
    }
}
