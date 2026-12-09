package com.rotalex.videostudio.studio.server

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioTunnelTest {

    @TempDir
    lateinit var temp: Path

    private class FakeHandle : TunnelHandle {
        var closed = false
        override fun close() {
            closed = true
        }
    }

    private class FakeLauncher(
        private val lines: List<String>,
    ) : TunnelLauncher {
        var command: List<String>? = null
        val handle = FakeHandle()

        override fun launch(command: List<String>, onLine: (String) -> Unit): TunnelHandle {
            this.command = command
            lines.forEach(onLine)
            return handle
        }
    }

    @Test
    fun `quick tunnel parses the trycloudflare url and records it`() {
        val launcher = FakeLauncher(
            listOf(
                "INF Starting tunnel",
                "INF Requesting new quick Tunnel on trycloudflare.com...",
                "|  https://abc-def-123.trycloudflare.com  |",
            ),
        )
        val tunnel = CloudflareTunnel(launcher, temp, urlTimeoutMs = 1_000)
        val seen = mutableListOf<String>()

        val info = tunnel.start(mode = "quick", port = 8080, name = null, onUrl = { seen += it })

        assertEquals(
            listOf("cloudflared", "tunnel", "--url", "http://127.0.0.1:8080", "--no-autoupdate"),
            launcher.command,
        )
        assertEquals("https://abc-def-123.trycloudflare.com", info.url)
        assertEquals(listOf(info.url), seen)
        assertEquals("quick", info.mode)
        assertEquals(8080, info.localPort)
        val record = Files.readString(temp.resolve("jobs/tunnel.json"))
        assertTrue(record.contains("abc-def-123.trycloudflare.com"), "record: $record")
        assertTrue(record.contains("\"mode\": \"quick\""), "record: $record")

        tunnel.close()
        assertTrue(launcher.handle.closed)
    }

    @Test
    fun `named tunnel runs by name and parses its url`() {
        val launcher = FakeLauncher(listOf("INF https://studio.example.com is ready"))
        val tunnel = CloudflareTunnel(launcher, temp, urlTimeoutMs = 1_000)

        val info = tunnel.start(mode = "named", port = 9000, name = "my-studio")

        assertEquals(listOf("cloudflared", "tunnel", "run", "my-studio"), launcher.command)
        assertEquals("https://studio.example.com", info.url)
        assertEquals("my-studio", info.name)
    }

    @Test
    fun `missing url times out with a null record`() {
        val launcher = FakeLauncher(listOf("INF no url here"))
        val tunnel = CloudflareTunnel(launcher, temp, urlTimeoutMs = 50)

        val info = tunnel.start(mode = "quick", port = 8080, name = null)

        assertNull(info.url)
        assertTrue(Files.readString(temp.resolve("jobs/tunnel.json")).contains("\"url\": null"))
        assertTrue(!launcher.handle.closed)
        tunnel.close()
        assertTrue(launcher.handle.closed)
    }

    @Test
    fun `parser only accepts matching hosts per mode`() {
        assertEquals(
            "https://a-b.trycloudflare.com",
            parseTunnelUrl("x https://a-b.trycloudflare.com y", mode = "quick"),
        )
        assertNull(parseTunnelUrl("x https://example.com y", mode = "quick"))
        assertEquals(
            "https://example.com/path",
            parseTunnelUrl("x https://example.com/path y", mode = "named"),
        )
        assertNull(parseTunnelUrl("no url at all", mode = "named"))
    }
}
