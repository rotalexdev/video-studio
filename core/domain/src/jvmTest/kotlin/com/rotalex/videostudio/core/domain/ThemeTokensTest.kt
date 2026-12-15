package com.rotalex.videostudio.core.domain

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThemeTokensTest {
    private fun pack(
        light: Map<String, String>,
        dark: Map<String, String> = light,
    ): ThemeTokens =
        ThemeTokens(
            meta = ThemeMeta(account = "demo", seed = "#7C3AED", variant = "tonal-spot"),
            light = light,
            dark = dark,
        )

    @Test
    fun `color resolves light and dark roles`() {
        val tokens =
            pack(
                light = mapOf("primary" to "#732EE4"),
                dark = mapOf("primary" to "#D2BBFF"),
            )

        assertEquals("#732EE4", tokens.color("primary", dark = false))
        assertEquals("#D2BBFF", tokens.color("primary", dark = true))
        assertNull(tokens.color("missing-role", dark = false))
    }

    @Test
    fun `missingRoles reports canonical roles absent from the scheme`() {
        val tokens =
            pack(light = mapOf("primary" to "#732EE4"))

        val missing = tokens.missingRoles(dark = false)

        assertEquals(ThemeTokens.SCHEME_ROLES.size - 1, missing.size)
        assertTrue("primary" !in missing)
        assertTrue("surface-container-highest" in missing)
    }

    @Test
    fun `full scheme has no missing roles`() {
        val full = ThemeTokens.SCHEME_ROLES.associateWith { "#000000" }

        assertTrue(pack(full).missingRoles(dark = false).isEmpty())
        assertTrue(pack(full).missingRoles(dark = true).isEmpty())
    }

    @Test
    fun `relative luminance of black is zero and white is one`() {
        assertEquals(0.0, ThemeTokens.relativeLuminance("#000000"), 1e-9)
        assertEquals(1.0, ThemeTokens.relativeLuminance("#FFFFFF"), 1e-9)
    }

    @Test
    fun `contrast ratio of black on white is twenty one to one`() {
        assertEquals(21.0, ThemeTokens.contrastRatio("#000000", "#FFFFFF"), 1e-9)
        assertEquals(21.0, ThemeTokens.contrastRatio("#FFFFFF", "#000000"), 1e-9)
    }

    @Test
    fun `contrast ratio of a color with itself is one`() {
        assertEquals(1.0, ThemeTokens.contrastRatio("#732EE4", "#732EE4"), 1e-9)
    }

    @Test
    fun `invalid hex is rejected in both parsers`() {
        assertFailsWith<IllegalArgumentException> { ThemeTokens.relativeLuminance("732EE4") }
        assertFailsWith<IllegalArgumentException> { ThemeTokens.relativeLuminance("#XYZ123") }
        assertFailsWith<IllegalArgumentException> { ThemeTokens.contrastRatio("#12345", "#FFFFFF") }
    }

    @Test
    fun `meta defaults contrast level and nullable voice`() {
        val meta = ThemeMeta(account = "demo", seed = "#7C3AED", variant = "tonal-spot")

        assertEquals(0, meta.contrastLevel)
        assertNull(meta.voice)
        assertEquals("demo", meta.account)
    }
}
