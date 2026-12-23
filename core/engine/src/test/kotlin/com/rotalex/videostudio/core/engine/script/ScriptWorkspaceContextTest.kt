package com.rotalex.videostudio.core.engine.script

import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.AccountValidation
import com.rotalex.videostudio.core.domain.LegacyImportResult
import com.rotalex.videostudio.core.domain.StyleBible
import com.rotalex.videostudio.core.domain.ports.AccountStore
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScriptWorkspaceContextTest {
    @TempDir
    lateinit var temp: Path

    private class FakeAccountStore(
        private val bundles: Map<String, AccountBundle> = emptyMap(),
    ) : AccountStore {
        override fun list(): List<Account> = bundles.values.map { it.account }

        override fun get(id: String): AccountBundle? = bundles[id]

        override fun create(bundle: AccountBundle): Unit = throw UnsupportedOperationException("unused")

        override fun update(
            id: String,
            bundle: AccountBundle,
        ): Unit = throw UnsupportedOperationException("unused")

        override fun delete(id: String): Unit = throw UnsupportedOperationException("unused")

        override fun validate(bundle: AccountBundle): AccountValidation = throw UnsupportedOperationException("unused")

        override fun exportBundle(id: String): ByteArray = throw UnsupportedOperationException("unused")

        override fun importBundle(
            bytes: ByteArray,
            force: Boolean,
        ): AccountBundle = throw UnsupportedOperationException("unused")

        override fun importLegacy(
            payload: Path,
            force: Boolean,
        ): LegacyImportResult = throw UnsupportedOperationException("unused")
    }

    private fun bundle(
        id: String,
        phrases: List<String> = emptyList(),
        vocab: List<String> = emptyList(),
        maxWords: Int = 18,
    ): AccountBundle =
        AccountBundle(
            account = Account(id = id, label = id, seed = "#112233", variant = "v", voiceId = "voz"),
            bible =
                StyleBible(
                    account = id,
                    name = id,
                    forbiddenPhrases = phrases,
                    avoidedVocab = vocab,
                    maxWords = maxWords,
                ),
        )

    private fun writeLegacyBible(
        payload: Path,
        account: String,
        phrases: String,
    ) {
        val biblias = payload.resolve("fabrica-guiones").resolve("biblias")
        Files.createDirectories(biblias)
        Files.writeString(
            biblias.resolve("$account.yml"),
            "frases_prohibidas:\n  - $phrases\nvocab_evitado:\n  - legacy-word\nmax_palabras: 9\n",
        )
    }

    private fun writeLegacyAccounts(
        payload: Path,
        vararg ids: String,
    ) {
        val fabrica = payload.resolve("fabrica-guiones")
        Files.createDirectories(fabrica)
        val entries = ids.joinToString("\n") { "  - id: $it" }
        Files.writeString(fabrica.resolve("cuentas.yml"), "cuentas:\n$entries\n")
    }

    @Test
    fun `legacy bible wins over the store bible`() {
        val payload = temp.resolve("legacy")
        writeLegacyBible(payload, "riqueza_mental", "legacy-phrase")
        val store = FakeAccountStore(mapOf("riqueza_mental" to bundle("riqueza_mental", listOf("store-phrase"))))
        val context = ScriptWorkspaceContext(payload, store)

        val bible = context.bibleOf("riqueza_mental")

        assertEquals(listOf("legacy-phrase"), bible.forbiddenPhrases)
        assertEquals(listOf("legacy-word"), bible.avoidedVocab)
        assertEquals(9, bible.maxWords)
    }

    @Test
    fun `store bible wins over empty when no legacy file exists`() {
        val store =
            FakeAccountStore(
                mapOf("estoico" to bundle("estoico", listOf("store-phrase"), listOf("store-word"), 7)),
            )
        val context = ScriptWorkspaceContext(temp.resolve("legacy"), store)

        val bible = context.bibleOf("estoico")

        assertEquals(listOf("store-phrase"), bible.forbiddenPhrases)
        assertEquals(listOf("store-word"), bible.avoidedVocab)
        assertEquals(7, bible.maxWords)
    }

    @Test
    fun `bible is empty when neither legacy nor store has the account`() {
        val context = ScriptWorkspaceContext(temp.resolve("legacy"), FakeAccountStore())

        val bible = context.bibleOf("nobody")

        assertEquals(emptyList(), bible.forbiddenPhrases)
        assertEquals(emptyList(), bible.avoidedVocab)
        assertEquals(null, bible.maxWords)
    }

    @Test
    fun `account ids come from legacy cuentas in file order`() {
        val payload = temp.resolve("legacy")
        writeLegacyAccounts(payload, "legacy2", "legacy1")
        val store = FakeAccountStore(mapOf("store1" to bundle("store1")))
        val context = ScriptWorkspaceContext(payload, store)

        assertEquals(listOf("legacy2", "legacy1"), context.accountIds())
    }

    @Test
    fun `account ids fall back to the store when no legacy cuentas exist`() {
        val store = FakeAccountStore(mapOf("store1" to bundle("store1"), "store2" to bundle("store2")))
        val context = ScriptWorkspaceContext(temp.resolve("legacy"), store)

        assertEquals(listOf("store1", "store2"), context.accountIds())
    }

    @Test
    fun `vault manual text is read when present and null when absent`() {
        val payload = temp.resolve("legacy")
        val context = ScriptWorkspaceContext(payload, FakeAccountStore())
        assertNull(context.vaultManualText())

        val manual = payload.resolve("fabrica-guiones").resolve("boveda").resolve("manual.yml")
        Files.createDirectories(manual.parent)
        Files.writeString(manual, "manual-body")
        assertEquals("manual-body", context.vaultManualText())
    }

    @Test
    fun `traversal account id is rejected without reading outside biblias`() {
        val payload = temp.resolve("legacy")
        val fabrica = payload.resolve("fabrica-guiones")
        Files.createDirectories(fabrica.resolve("biblias"))
        Files.writeString(
            fabrica.resolve("secret.yml"),
            "frases_prohibidas:\n  - outside-phrase\n",
        )
        val context = ScriptWorkspaceContext(payload, FakeAccountStore())

        val bible = context.bibleOf("../secret")

        assertEquals(emptyList(), bible.forbiddenPhrases)
    }

    @Test
    fun `legacy payload root and store root stay separate`() {
        val payload = temp.resolve("legacy")
        writeLegacyBible(payload, "legacy-only", "legacy-phrase")
        writeLegacyAccounts(payload, "legacy-only")
        val store = FakeAccountStore(mapOf("store-only" to bundle("store-only", listOf("store-phrase"))))
        val context = ScriptWorkspaceContext(payload, store)

        assertEquals(listOf("legacy-phrase"), context.bibleOf("legacy-only").forbiddenPhrases)
        assertEquals(listOf("store-phrase"), context.bibleOf("store-only").forbiddenPhrases)
        assertEquals(listOf("legacy-only"), context.accountIds())
    }
}
