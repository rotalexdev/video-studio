package com.rotalex.videostudio.core.engine.script

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.ports.AccountStore
import com.rotalex.videostudio.core.engine.ab.HookBibleInput
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import java.nio.file.Files
import java.nio.file.Path

/**
 * Workspace assembly shared by the script tools (idea 47): the
 * legacy payload root and the account store stay separate roots,
 * exactly as the CLI call sites had them — with `--legacy`,
 * bibles, accounts and the vault manual read from the legacy
 * payload while the store still roots at the detected workspace.
 * The server passes its `workspaceRoot` as the payload and its
 * injected store (or a file store over the same root).
 */
class ScriptWorkspaceContext(
    private val payloadRoot: Path,
    private val accountStore: AccountStore,
) {
    private val yaml =
        Yaml(
            configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
        )

    /**
     * The hook bible of one account: the legacy
     * `fabrica-guiones/biblias/<account>.yml` when present, else
     * the account store bible, else an empty bible. A resolved
     * legacy path outside the `biblias` directory is rejected
     * before any read (containment, not an id pattern, so legacy
     * ids keep working).
     */
    fun bibleOf(account: String): HookBibleInput {
        val legacy = legacyBible(account)
        val stored = if (legacy == null) accountStore.get(account)?.bible else null
        return when {
            legacy != null -> legacy
            stored != null ->
                HookBibleInput(
                    forbiddenPhrases = stored.forbiddenPhrases,
                    avoidedVocab = stored.avoidedVocab,
                    maxWords = stored.maxWords,
                )
            else -> HookBibleInput()
        }
    }

    /**
     * Account ids in legacy `cuentas.yml` file order when the
     * legacy file exists, else the account store list. A corrupt
     * legacy file throws, exactly like the CLI call sites.
     */
    fun accountIds(): List<String> {
        val legacy = IdentityChecker().readLegacyAccounts(payloadRoot)
        return legacy?.map { it.id } ?: accountStore.list().map { it.id }
    }

    /** The vault manual text, or null when `boveda/manual.yml` is absent. */
    fun vaultManualText(): String? {
        val manualFile = payloadRoot.resolve("fabrica-guiones").resolve("boveda").resolve("manual.yml")
        return if (Files.isRegularFile(manualFile)) Files.readString(manualFile) else null
    }

    private fun legacyBible(account: String): HookBibleInput? {
        val biblias =
            payloadRoot
                .resolve("fabrica-guiones")
                .resolve("biblias")
                .toAbsolutePath()
                .normalize()
        val file = biblias.resolve("$account.yml").normalize()
        val decoded =
            if (file.startsWith(biblias) && Files.isRegularFile(file)) {
                runCatching { yaml.decodeFromString<LegacyBibleFile>(Files.readString(file)) }.getOrNull()
            } else {
                null
            }
        return decoded?.let { bible ->
            HookBibleInput(
                forbiddenPhrases = bible.frasesProhibidas ?: emptyList(),
                avoidedVocab = bible.vocabEvitado ?: emptyList(),
                maxWords = bible.maxPalabras,
            )
        }
    }

    @Serializable
    private data class LegacyBibleFile(
        @SerialName("frases_prohibidas") val frasesProhibidas: List<String>? = null,
        @SerialName("vocab_evitado") val vocabEvitado: List<String>? = null,
        @SerialName("max_palabras") val maxPalabras: Int? = null,
    )
}
