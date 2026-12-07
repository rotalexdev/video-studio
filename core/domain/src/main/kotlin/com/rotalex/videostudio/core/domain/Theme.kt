package com.rotalex.videostudio.core.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Provenance and seed of one per-account color pack.
 */
@Serializable
data class ThemeMeta(
    val account: String,
    val seed: String,
    val variant: String,
    val contrastLevel: Int = 0,
    @SerialName("voz") val voice: String? = null,
)

/**
 * One per-account M3 token pack: meta, light/dark schemes of the 36
 * canonical roles (72 total), and the reference tonal palettes.
 */
@Serializable
data class ThemeTokens(
    val meta: ThemeMeta,
    val light: Map<String, String>,
    val dark: Map<String, String>,
    val refPalette: Map<String, Map<String, String>> = emptyMap(),
) {
    fun color(role: String, dark: Boolean): String? = (if (dark) this.dark else light)[role]

    fun missingRoles(dark: Boolean): List<String> {
        val scheme = if (dark) this.dark else light
        return SCHEME_ROLES.filter { it !in scheme }
    }

    companion object {
        val SCHEME_ROLES: List<String> = listOf(
            "primary",
            "on-primary",
            "primary-container",
            "on-primary-container",
            "secondary",
            "on-secondary",
            "secondary-container",
            "on-secondary-container",
            "tertiary",
            "on-tertiary",
            "tertiary-container",
            "on-tertiary-container",
            "error",
            "on-error",
            "error-container",
            "on-error-container",
            "background",
            "on-background",
            "surface",
            "on-surface",
            "surface-variant",
            "on-surface-variant",
            "outline",
            "outline-variant",
            "shadow",
            "scrim",
            "inverse-surface",
            "inverse-on-surface",
            "inverse-primary",
            "surface-dim",
            "surface-bright",
            "surface-container-lowest",
            "surface-container-low",
            "surface-container",
            "surface-container-high",
            "surface-container-highest",
        )

        fun relativeLuminance(hex: String): Double {
            val (red, green, blue) = parseHex(hex)
            fun linear(channel: Int): Double {
                val value = channel / 255.0
                return if (value <= 0.04045) {
                    value / 12.92
                } else {
                    ((value + 0.055) / 1.055).pow(2.4)
                }
            }
            return 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
        }

        fun contrastRatio(first: String, second: String): Double {
            val firstLuminance = relativeLuminance(first)
            val secondLuminance = relativeLuminance(second)
            val lighter = max(firstLuminance, secondLuminance)
            val darker = min(firstLuminance, secondLuminance)
            return (lighter + 0.05) / (darker + 0.05)
        }

        private fun parseHex(hex: String): Triple<Int, Int, Int> {
            require(hex.length == 7 && hex[0] == '#') { "Invalid hex color: $hex" }
            return try {
                Triple(
                    hex.substring(1, 3).toInt(16),
                    hex.substring(3, 5).toInt(16),
                    hex.substring(5, 7).toInt(16),
                )
            } catch (error: NumberFormatException) {
                throw IllegalArgumentException("Invalid hex color: $hex")
            }
        }
    }
}
