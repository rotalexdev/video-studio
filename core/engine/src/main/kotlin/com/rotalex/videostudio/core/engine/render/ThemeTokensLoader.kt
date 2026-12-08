package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.ThemeTokens
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * Loads per-account M3 token packs.
 *
 * The three legacy packs are bundled byte-identical as resources;
 * external token files in the same shape can be loaded by path.
 * Unknown JSON fields are ignored, so packs keep working as the
 * upstream generator adds metadata.
 */
class ThemeTokensLoader(
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    fun loadBundled(account: String): ThemeTokens {
        require(account in BUNDLED_ACCOUNTS) {
            "Unknown theme account: $account (available: ${BUNDLED_ACCOUNTS.joinToString(", ")})"
        }
        val text = javaClass.getResourceAsStream("/theme/$account.json")
            ?.bufferedReader()?.use { it.readText() }
            ?: error("Bundled theme not found: $account")
        return loadText(text)
    }

    fun load(path: Path): ThemeTokens {
        require(Files.isRegularFile(path)) { "Theme file not found: $path" }
        return loadText(Files.readString(path))
    }

    fun loadText(text: String): ThemeTokens =
        json.decodeFromString(ThemeTokens.serializer(), text)

    companion object {
        val BUNDLED_ACCOUNTS: List<String> = listOf(
            "estoico_diario",
            "mentalidad_feroz",
            "riqueza_mental",
        )

        fun bundledAccounts(): List<String> = BUNDLED_ACCOUNTS

        /**
         * The dark-scheme palette subset embedded in generated render
         * scenes, in canonical role order, skipping missing roles.
         */
        fun paletteRoles(tokens: ThemeTokens): Map<String, String> =
            FramesGenerator.PALETTE_ROLES.mapNotNull { role ->
                tokens.color(role, dark = true)?.let { role to it }
            }.toMap()

        /**
         * Dark-scheme roles embedded in generated poster scenes: the
         * card palette subset plus the container roles the poster
         * templates read.
         */
        fun posterRoles(tokens: ThemeTokens): Map<String, String> {
            val roles = paletteRoles(tokens).toMutableMap()
            for (role in POSTER_EXTRA_ROLES) {
                tokens.color(role, dark = true)?.let { roles[role] = it }
            }
            return roles
        }

        val POSTER_EXTRA_ROLES: List<String> = listOf(
            "primary-container",
            "on-primary-container",
            "secondary-container",
            "on-secondary-container",
            "tertiary-container",
            "on-tertiary-container",
            "surface-container",
        )
    }
}
