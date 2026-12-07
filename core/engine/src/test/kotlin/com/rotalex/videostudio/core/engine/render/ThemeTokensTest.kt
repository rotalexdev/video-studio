package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.ThemeMeta
import com.rotalex.videostudio.core.domain.ThemeTokens
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class ThemeTokensTest {
    @Test
    fun `bundled mentalidad pack loads the full 72 roles`() {
        val tokens = ThemeTokensLoader().loadBundled("mentalidad_feroz")

        assertEquals("mentalidad_feroz", tokens.meta.account)
        assertEquals("#C62828", tokens.meta.seed)
        assertEquals("vibrant", tokens.meta.variant)
        assertEquals("em_alex", tokens.meta.voice)
        assertEquals(36, tokens.light.size)
        assertEquals(36, tokens.dark.size)
        assertTrue(tokens.missingRoles(dark = false).isEmpty())
        assertTrue(tokens.missingRoles(dark = true).isEmpty())
        assertEquals("#c00016", tokens.color("primary", dark = false))
        assertEquals("#ffb4ac", tokens.color("primary", dark = true))
        assertEquals("#c00016", tokens.refPalette.getValue("primary").getValue("40"))
        assertEquals(
            setOf("primary", "secondary", "tertiary", "error", "neutral", "neutral-variant"),
            tokens.refPalette.keys,
        )
    }

    @Test
    fun `bundled accounts are the three legacy packs`() {
        assertEquals(
            listOf("estoico_diario", "mentalidad_feroz", "riqueza_mental"),
            ThemeTokensLoader.bundledAccounts(),
        )
        val estoico = ThemeTokensLoader().loadBundled("estoico_diario")
        assertEquals("#4A635D", estoico.meta.seed)
        assertEquals("neutral", estoico.meta.variant)
    }

    @Test
    fun `unknown bundled account is a configuration error`() {
        val error = assertFailsWith<IllegalArgumentException> {
            ThemeTokensLoader().loadBundled("ghost")
        }

        assertTrue(error.message!!.contains("ghost"), error.message)
    }

    @Test
    fun `missing roles are reported in canonical order`() {
        val tokens = ThemeTokens(
            meta = ThemeMeta(account = "x", seed = "#000000", variant = "neutral"),
            light = mapOf("primary" to "#111111"),
            dark = emptyMap(),
        )

        val lightMissing = tokens.missingRoles(dark = false)
        assertEquals(35, lightMissing.size)
        assertEquals("on-primary", lightMissing.first())
        assertEquals(36, tokens.missingRoles(dark = true).size)
        assertNull(tokens.color("primary", dark = true))
    }

    @Test
    fun `contrast ratio follows wcag luminance`() {
        assertEquals(21.0, ThemeTokens.contrastRatio("#000000", "#ffffff"), 0.001)
        assertEquals(1.0, ThemeTokens.contrastRatio("#c00016", "#c00016"), 0.001)
        assertEquals(4.54, ThemeTokens.contrastRatio("#767676", "#ffffff"), 0.02)
        assertEquals(21.0, ThemeTokens.contrastRatio("#ffffff", "#000000"), 0.001)
    }

    @Test
    fun `malformed hex colors are rejected`() {
        assertFailsWith<IllegalArgumentException> {
            ThemeTokens.contrastRatio("red", "#ffffff")
        }
        assertFailsWith<IllegalArgumentException> {
            ThemeTokens.relativeLuminance("#12")
        }
    }

    @Test
    fun `loader ignores unknown meta fields`() {
        val tokens = ThemeTokensLoader().loadText(
            """{"meta":{"account":"x","seed":"#000000","variant":"neutral","extra":1},""" +
                """"light":{"primary":"#111111"},"dark":{},"refPalette":{}}""",
        )

        assertEquals("x", tokens.meta.account)
        assertEquals(mapOf("primary" to "#111111"), tokens.light)
    }
}
