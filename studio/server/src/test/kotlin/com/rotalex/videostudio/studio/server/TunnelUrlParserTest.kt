package com.rotalex.videostudio.studio.server

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TunnelUrlParserTest {

    @Test
    fun `quick mode extracts the trycloudflare url`() {
        val line = "INF https://brave-fox-42.trycloudflare.com listo"
        assertEquals("https://brave-fox-42.trycloudflare.com", parseTunnelUrl(line, "quick"))
    }

    @Test
    fun `quick mode trims trailing punctuation`() {
        assertEquals(
            "https://brave-fox-42.trycloudflare.com",
            parseTunnelUrl("(https://brave-fox-42.trycloudflare.com).", "quick"),
        )
        assertEquals(
            "https://brave-fox-42.trycloudflare.com",
            parseTunnelUrl("https://brave-fox-42.trycloudflare.com/", "quick"),
        )
    }

    @Test
    fun `quick mode ignores other hosts and unknown modes behave as quick`() {
        assertNull(parseTunnelUrl("https://example.com", "quick"))
        assertNull(parseTunnelUrl("https://example.com", "cualquier-modo"))
        assertEquals(
            "https://brave-fox-42.trycloudflare.com",
            parseTunnelUrl("https://brave-fox-42.trycloudflare.com", "cualquier-modo"),
        )
    }

    @Test
    fun `named mode accepts any https url and trims it`() {
        assertEquals(
            "https://tunnel.example.com",
            parseTunnelUrl("url: https://tunnel.example.com,", "named"),
        )
        assertNull(parseTunnelUrl("http://tunnel.example.com", "named"))
    }

    @Test
    fun `lines without urls parse to null`() {
        assertNull(parseTunnelUrl("cloudflared arrancando", "quick"))
        assertNull(parseTunnelUrl("", "named"))
    }
}
