package com.rotalex.videostudio.androidapp

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudioEndpointResolverTest {

    private fun resolve(
        debuggable: Boolean,
        storedUrl: String? = null,
        storedToken: String? = null,
        intentUrl: String? = null,
        intentToken: String? = null,
    ): EndpointResolution = StudioEndpointResolver.resolve(
        isDebuggable = debuggable,
        storedBaseUrl = storedUrl,
        storedToken = storedToken,
        intentBaseUrl = intentUrl,
        intentToken = intentToken,
    )

    @Test
    fun `release uses stored configuration`() {
        val result = resolve(
            debuggable = false,
            storedUrl = "https://studio.example.com/",
            storedToken = "s3cret",
        )
        assertTrue(result is EndpointResolution.Configured)
        assertEquals("https://studio.example.com", (result as EndpointResolution.Configured).config.baseUrl)
        assertEquals("s3cret", result.config.token)
    }

    @Test
    fun `release without stored configuration is missing even when intent extras are present`() {
        val result = resolve(
            debuggable = false,
            intentUrl = "http://10.0.2.2:8080",
            intentToken = "from-intent",
        )
        assertEquals(EndpointResolution.Missing, result)
    }

    @Test
    fun `release never falls back to the emulator default`() {
        assertEquals(EndpointResolution.Missing, resolve(debuggable = false))
    }

    @Test
    fun `debug falls back to intent extras`() {
        val result = resolve(
            debuggable = true,
            intentUrl = "http://192.168.1.10:8080",
            intentToken = "dev-token",
        ) as EndpointResolution.Configured
        assertEquals("http://192.168.1.10:8080", result.config.baseUrl)
        assertEquals("dev-token", result.config.token)
    }

    @Test
    fun `debug falls back to the emulator host default last`() {
        val result = resolve(debuggable = true) as EndpointResolution.Configured
        assertEquals(DEBUG_DEFAULT_BASE_URL, result.config.baseUrl)
        assertNull(result.config.token)
    }

    @Test
    fun `stored configuration wins over intent extras in debug`() {
        val result = resolve(
            debuggable = true,
            storedUrl = "https://stored.example.com",
            storedToken = "stored-token",
            intentUrl = "http://10.0.2.2:8080",
            intentToken = "intent-token",
        ) as EndpointResolution.Configured
        assertEquals("https://stored.example.com", result.config.baseUrl)
        assertEquals("stored-token", result.config.token)
    }

    @Test
    fun `blank stored values count as missing`() {
        assertEquals(
            EndpointResolution.Missing,
            resolve(debuggable = false, storedUrl = "  ", storedToken = "x"),
        )
        val debug = resolve(
            debuggable = true,
            storedUrl = " ",
            intentUrl = "http://192.168.1.10:8080",
        ) as EndpointResolution.Configured
        assertEquals("http://192.168.1.10:8080", debug.config.baseUrl)
    }

    @Test
    fun `trailing slashes and surrounding spaces are trimmed from the stored url`() {
        val result =
            resolve(
                debuggable = false,
                storedUrl = "  https://studio.example.com///  ",
                storedToken = "s3cret",
            ) as EndpointResolution.Configured
        assertEquals("https://studio.example.com", result.config.baseUrl)
    }

    @Test
    fun `release still configures with a blank stored token`() {
        val result =
            resolve(
                debuggable = false,
                storedUrl = "https://studio.example.com",
                storedToken = "   ",
            ) as EndpointResolution.Configured
        assertNull(result.config.token)
    }

    @Test
    fun `debug prefers the intent token when the stored token is blank`() {
        val result =
            resolve(
                debuggable = true,
                storedUrl = "https://stored.example.com",
                storedToken = " ",
                intentToken = "intent-token",
            ) as EndpointResolution.Configured
        assertEquals("intent-token", result.config.token)
    }

    @Test
    fun `debug falls back to the default when the intent url is blank`() {
        val result =
            resolve(
                debuggable = true,
                intentUrl = "   ",
            ) as EndpointResolution.Configured
        assertEquals(DEBUG_DEFAULT_BASE_URL, result.config.baseUrl)
        assertNull(result.config.token)
    }
}
