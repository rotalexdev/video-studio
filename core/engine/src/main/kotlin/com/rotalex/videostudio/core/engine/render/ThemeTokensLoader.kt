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
    }
}
