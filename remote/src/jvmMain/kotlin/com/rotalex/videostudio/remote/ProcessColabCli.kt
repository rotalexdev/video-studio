package com.rotalex.videostudio.remote

import com.rotalex.videostudio.remote.ColabCli
import java.nio.file.Files
import java.nio.file.Path

/**
 * Production [ColabCli]: drives the real `colab` binary as a
 * child process (argument lists only, never a shell). Uploads
 * and exec scripts travel through temp files; downloads land
 * in temp files whose bytes are returned. A missing binary
 * surfaces as exit 127 instead of an escaping IOException.
 */
class ProcessColabCli(
    private val binary: String = "colab",
) : ColabCli {

    override fun run(command: List<String>): Int = execute(listOf(binary) + command).exitCode

    override fun upload(session: String, localZip: ByteArray, remotePath: String): Int {
        val zipFile = Files.createTempFile("video-studio-bundle-", ".zip")
        return try {
            Files.write(zipFile, localZip)
            execute(listOf(binary, "upload", "-s", session, zipFile.toString(), remotePath)).exitCode
        } finally {
            runCatching { Files.deleteIfExists(zipFile) }
        }
    }

    override fun download(session: String, remotePath: String): ByteArray {
        val local = Files.createTempFile("video-studio-download-", ".bin")
        return try {
            val result = execute(listOf(binary, "download", "-s", session, remotePath, local.toString()))
            check(result.exitCode == 0) {
                "colab download failed (${result.exitCode}): ${result.output.trim()}"
            }
            Files.readAllBytes(local)
        } finally {
            runCatching { Files.deleteIfExists(local) }
        }
    }

    override fun readRemoteFile(session: String, remotePath: String): String? {
        val result = execute(listOf(binary, "exec", "-s", session, "--", "cat", remotePath))
        return if (result.exitCode == 0) result.output else null
    }

    override fun stop(session: String): Int =
        execute(listOf(binary, "stop", "-s", session)).exitCode

    private data class Outcome(val exitCode: Int, val output: String)

    private fun execute(command: List<String>): Outcome {
        val process = try {
            ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
        } catch (_: Exception) {
            return Outcome(127, "binary not found: ${command.firstOrNull()}")
        }
        val output = process.inputStream.bufferedReader().readText()
        val code = process.waitFor()
        return Outcome(code, output)
    }
}
