package com.rotalex.videostudio.render

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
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
    val primaryContainer: Color = Color(0xFF66231E),
    val onPrimaryContainer: Color = Color(0xFFFFDAD5),
    val secondaryContainer: Color = Color(0xFF53433F),
    val onSecondaryContainer: Color = Color(0xFFE9D9D3),
    val tertiaryContainer: Color = Color(0xFF5C4033),
    val onTertiaryContainer: Color = Color(0xFFFFDCC2),
    val surfaceContainer: Color = Color(0xFF3A2420),
) {
    /**
     * The Material3 [ColorScheme] view of this palette, for wrapping
     * templates in `MaterialTheme` and reading roles from
     * `MaterialTheme.colorScheme`.
     */
    fun toColorScheme(): ColorScheme = darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = muted,
        onSecondary = onBg,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = accent,
        onTertiary = onAccent,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = bg,
        onBackground = onBg,
        surface = bg,
        onSurface = onBg,
        onSurfaceVariant = muted,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = panel,
    )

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
            primaryContainer = roles.parseOrDefault("primary-container", Default.primaryContainer),
            onPrimaryContainer = roles.parseOrDefault("on-primary-container", Default.onPrimaryContainer),
            secondaryContainer = roles.parseOrDefault("secondary-container", Default.secondaryContainer),
            onSecondaryContainer = roles.parseOrDefault("on-secondary-container", Default.onSecondaryContainer),
            tertiaryContainer = roles.parseOrDefault("tertiary-container", Default.tertiaryContainer),
            onTertiaryContainer = roles.parseOrDefault("on-tertiary-container", Default.onTertiaryContainer),
            surfaceContainer = roles.parseOrDefault("surface-container", Default.surfaceContainer),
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
