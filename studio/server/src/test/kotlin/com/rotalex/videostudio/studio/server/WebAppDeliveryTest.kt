package com.rotalex.videostudio.studio.server

import io.mockk.coEvery
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class WebAppDeliveryTest {

    @TempDir
    lateinit var temp: Path

    private class FetchLog {
        val requested = mutableListOf<String>()
    }

    private fun fakeFetcher(
        responses: Map<String, ByteArray>,
        log: FetchLog = FetchLog(),
    ): WebAppFetcher = mockk<WebAppFetcher> {
        coEvery { fetch(any()) } answers {
            val url = firstArg<String>()
            log.requested += url
            responses[url] ?: error("404: $url")
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun zip(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun releaseResponses(
        version: String,
        entries: Map<String, String> = mapOf(
            "index.html" to "<html>webapp</html>",
            "studio.js" to "console.log(1)",
        ),
        corruptChecksum: Boolean = false,
    ): Map<String, ByteArray> {
        val bundle = zip(entries)
        val asset = "video-studio-webapp-$version.zip"
        val expectedHash = if (corruptChecksum) "0".repeat(64) else sha256(bundle)
        return mapOf(
            "https://github.com/rotalexdev/video-studio/releases/download/v$version/$asset" to bundle,
            "https://github.com/rotalexdev/video-studio/releases/download/v$version/checksums.txt" to
                "$expectedHash  $asset\n".toByteArray(),
        )
    }

    private fun responsesWithBundle(version: String, bundle: ByteArray): Map<String, ByteArray> {
        val asset = "video-studio-webapp-$version.zip"
        return mapOf(
            "https://github.com/rotalexdev/video-studio/releases/download/v$version/$asset" to bundle,
            "https://github.com/rotalexdev/video-studio/releases/download/v$version/checksums.txt" to
                "${sha256(bundle)}  $asset\n".toByteArray(),
        )
    }

    private fun delivery(
        version: String,
        fetcher: WebAppFetcher,
        cache: Path = temp.resolve("cache"),
    ): WebAppDelivery = WebAppDelivery(cacheRoot = cache, fetcher = fetcher, currentVersion = version)

    @Test
    fun `downloads verifies and installs the matching release bundle`() = runBlocking {
        val fetchLog = FetchLog()
        val fetcher = fakeFetcher(releaseResponses("0.2.0"), fetchLog)
        val installed = delivery("0.2.0", fetcher).ensureInstalled(null)

        assertEquals(temp.resolve("cache/0.2.0"), installed)
        assertEquals("<html>webapp</html>", Files.readString(installed.resolve("index.html")))
        assertTrue(
            fetchLog.requested.contains(
                "https://github.com/rotalexdev/video-studio/releases/download/v0.2.0/video-studio-webapp-0.2.0.zip",
            ),
            "requested: ${fetchLog.requested}",
        )

        fetchLog.requested.clear()
        val cached = delivery("0.2.0", fetcher).ensureInstalled(null)
        assertEquals(installed, cached)
        assertTrue(fetchLog.requested.isEmpty(), "cache hit fetched: ${fetchLog.requested}")
    }

    @Test
    fun `checksum mismatch is rejected and never installed`() = runBlocking {
        val fetcher = fakeFetcher(releaseResponses("0.2.0", corruptChecksum = true))

        assertFailsWith<IllegalStateException> {
            runBlocking { delivery("0.2.0", fetcher).ensureInstalled(null) }
        }
        assertFalse(Files.exists(temp.resolve("cache/0.2.0/index.html")))
    }

    @Test
    fun `traversal entries are rejected`() = runBlocking {
        val fetcher = fakeFetcher(
            releaseResponses(
                "0.2.0",
                entries = mapOf("../evil.txt" to "evil", "index.html" to "<html/>"),
            ),
        )

        assertFailsWith<IllegalStateException> {
            runBlocking { delivery("0.2.0", fetcher).ensureInstalled(null) }
        }
        assertFalse(Files.exists(temp.resolve("evil.txt")))
        assertFalse(Files.exists(temp.resolve("cache/evil.txt")))
    }

    @Test
    fun `a bundle without index html is rejected`() = runBlocking {
        val fetcher = fakeFetcher(releaseResponses("0.2.0", entries = mapOf("studio.js" to "x")))

        assertFailsWith<IllegalStateException> {
            runBlocking { delivery("0.2.0", fetcher).ensureInstalled(null) }
        }
    }

    @Test
    fun `snapshot builds resolve the latest release`() = runBlocking {
        val responses = releaseResponses("0.3.0") + (
            "https://api.github.com/repos/rotalexdev/video-studio/releases/latest" to
                """{"tag_name":"v0.3.0"}""".toByteArray()
            )
        val fetchLog = FetchLog()
        val fetcher = fakeFetcher(responses, fetchLog)

        val installed = delivery("0.1.0-SNAPSHOT", fetcher).ensureInstalled(null)

        assertEquals(temp.resolve("cache/0.3.0"), installed)
        assertTrue(fetchLog.requested.first().contains("api.github.com"), "requested: ${fetchLog.requested}")
    }

    @Test
    fun `offline snapshot builds fall back to the newest cached bundle`() = runBlocking {
        val cache = temp.resolve("cache/0.2.0")
        Files.createDirectories(cache)
        Files.writeString(cache.resolve("index.html"), "<html>cached</html>")
        val fetcher = fakeFetcher(emptyMap())

        val installed = delivery("0.1.0-SNAPSHOT", fetcher).ensureInstalled(null)

        assertEquals(cache, installed)
    }

    @Test
    fun `a local build takes precedence and skips the network`() = runBlocking {
        val local = temp.resolve("local")
        Files.createDirectories(local)
        Files.writeString(local.resolve("index.html"), "<html>local</html>")
        val fetchLog = FetchLog()
        val fetcher = fakeFetcher(emptyMap(), fetchLog)

        val installed = delivery("0.2.0", fetcher).ensureInstalled(local)

        assertEquals(local, installed)
        assertTrue(fetchLog.requested.isEmpty())
    }

    @Test
    fun `an entry over the size cap is rejected and never installed`() = runBlocking {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("index.html"))
            zip.write("<html/>".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("huge.bin"))
            val chunk = ByteArray(1024 * 1024)
            var remaining = WebAppDelivery.MAX_ZIP_ENTRY_BYTES + 1
            while (remaining > 0) {
                val count = minOf(remaining, chunk.size.toLong()).toInt()
                zip.write(chunk, 0, count)
                remaining -= count
            }
            zip.closeEntry()
        }
        val fetcher = fakeFetcher(responsesWithBundle("0.2.0", out.toByteArray()))

        // ensureInstalled wraps download failures in an
        // IllegalStateException carrying the original cap message.
        val error = assertFailsWith<IllegalStateException> {
            runBlocking { delivery("0.2.0", fetcher).ensureInstalled(null) }
        }
        assertTrue(error.message.orEmpty().contains("too large"), "message: ${error.message}")
        assertFalse(Files.exists(temp.resolve("cache/0.2.0/index.html")))
    }

    @Test
    fun `a bundle with too many entries is rejected`() = runBlocking {
        val entries = linkedMapOf("index.html" to "<html/>")
        repeat(WebAppDelivery.MAX_ZIP_ENTRIES) { index -> entries["f$index.txt"] = "x" }
        val fetcher = fakeFetcher(
            releaseResponses("0.2.0", entries = entries),
        )

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { delivery("0.2.0", fetcher).ensureInstalled(null) }
        }
        assertTrue(error.message.orEmpty().contains("too many"), "message: ${error.message}")
        assertFalse(Files.exists(temp.resolve("cache/0.2.0/index.html")))
    }

    @Test
    fun `no bundle anywhere fails with guidance`() {
        val error = assertFailsWith<IllegalStateException> {
            runBlocking { delivery("0.2.0", fakeFetcher(emptyMap())).ensureInstalled(null) }
        }
        assertTrue(error.message.orEmpty().contains(":studio:web:build"), "message: ${error.message}")
    }
}
