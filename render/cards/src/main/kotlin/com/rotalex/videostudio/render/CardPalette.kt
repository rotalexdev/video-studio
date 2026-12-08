package com.rotalex.videostudio.render

import androidx.compose.ui.graphics.Color
import com.rotalex.videostudio.core.domain.ThemeTokens

/**
 * The color roles every card reads. [Default] is the palette of the
 * validated spike designs; [from] builds a palette from one bundled
 * per-account M3 token pack, falling back per role to [Default] when a
 * role is missing or malformed.
 */
data class CardPalette(
    val bg: Color,
    val onBg: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val panel: Color,
) {
    companion object {
        val Default = CardPalette(
            bg = Color(0xFF271816),
            onBg = Color(0xFFFFEDEA),
            muted = Color(0xFFCDB8B3),
            accent = Color(0xFFFFB4AC),
            onAccent = Color(0xFF690007),
            panel = Color(0xFF3A2420),
        )

        fun from(tokens: ThemeTokens, dark: Boolean): CardPalette = CardPalette(
            bg = tokens.colorOrDefault("surface", dark, Default.bg),
            onBg = tokens.colorOrDefault("on-surface", dark, Default.onBg),
            muted = tokens.colorOrDefault("on-surface-variant", dark, Default.muted),
            accent = tokens.colorOrDefault("primary", dark, Default.accent),
            onAccent = tokens.colorOrDefault("on-primary", dark, Default.onAccent),
            panel = tokens.colorOrDefault("surface-container-high", dark, Default.panel),
        )

        private fun ThemeTokens.colorOrDefault(role: String, dark: Boolean, fallback: Color): Color =
            color(role, dark)?.let { parseHexColor(it) } ?: fallback

        private fun parseHexColor(hex: String): Color? {
            if (hex.length != 7 || hex[0] != '#') return null
            val red = hex.substring(1, 3).toIntOrNull(16) ?: return null
            val green = hex.substring(3, 5).toIntOrNull(16) ?: return null
            val blue = hex.substring(5, 7).toIntOrNull(16) ?: return null
            return Color(red = red, green = green, blue = blue, alpha = 255)
        }
    }
}
