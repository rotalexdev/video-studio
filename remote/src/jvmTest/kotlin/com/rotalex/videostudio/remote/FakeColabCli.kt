package com.rotalex.videostudio.remote

import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Scripted `colab` CLI double: records commands and serves canned files. */
class FakeColabCli(
    private val heartbeat: String? = """{"ts":1,"state":"running"}""",
    private val execFails: Boolean = false,
    private val downloadBytes: ByteArray? = null,
) : ColabCli {

    val commands = mutableListOf<List<String>>()

    override fun run(command: List<String>): Int {
        commands += command
        return if (execFails && command.firstOrNull() == "exec") 1 else 0
    }

    override fun upload(session: String, localZip: ByteArray, remotePath: String): Int {
        commands += listOf("upload", "-s", session, remotePath)
        return 0
    }

    override fun download(session: String, remotePath: String): ByteArray {
        commands += listOf("download", "-s", session, remotePath)
        downloadBytes?.let { return it }
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("render.mp4"))
            zip.write("fake-video".toByteArray())
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    override fun readRemoteFile(session: String, remotePath: String): String? {
        commands += listOf("cat", "-s", session, remotePath)
        return if (remotePath.endsWith("heartbeat.json")) heartbeat else "fake log line"
    }

    override fun stop(session: String): Int {
        commands += listOf("stop", "-s", session)
        return 0
    }
}
