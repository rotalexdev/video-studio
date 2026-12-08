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

        fun from(tokens: ThemeTokens, dark: Boolean): CardPalette =
            fromRoles(if (dark) tokens.dark else tokens.light)

        /**
         * Builds a palette from raw role hex values (e.g. the subset
         * embedded in a generated scene), falling back per role to
         * [Default] for missing or malformed values.
         */
        fun fromRoles(roles: Map<String, String>): CardPalette = CardPalette(
            bg = roles.parseOrDefault("surface", Default.bg),
            onBg = roles.parseOrDefault("on-surface", Default.onBg),
            muted = roles.parseOrDefault("on-surface-variant", Default.muted),
            accent = roles.parseOrDefault("primary", Default.accent),
            onAccent = roles.parseOrDefault("on-primary", Default.onAccent),
            panel = roles.parseOrDefault("surface-container-high", Default.panel),
        )

        private fun Map<String, String>.parseOrDefault(role: String, fallback: Color): Color =
            this[role]?.let { parseHexColor(it) } ?: fallback

        private fun parseHexColor(hex: String): Color? {
            if (hex.length != 7 || hex[0] != '#') return null
            val red = hex.substring(1, 3).toIntOrNull(16) ?: return null
            val green = hex.substring(3, 5).toIntOrNull(16) ?: return null
            val blue = hex.substring(5, 7).toIntOrNull(16) ?: return null
            return Color(red = red, green = green, blue = blue, alpha = 255)
        }
    }
}
