package com.rotalex.videostudio.core.accounts

import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.Recipe
import com.rotalex.videostudio.core.domain.Series
import com.rotalex.videostudio.core.domain.Stacking
import com.rotalex.videostudio.core.domain.StyleBible
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class FileAccountStoreTest {
    @TempDir
    lateinit var temp: Path

    private lateinit var store: FileAccountStore

    @BeforeEach
    fun setUp() {
        store = FileAccountStore(temp)
    }

    @Test
    fun `empty store lists no accounts`() {
        assertEquals(emptyList<Account>(), store.list())
    }

    @Test
    fun `create get list update delete round trip`() {
        val bundle = sampleBundle()

        store.create(bundle)

        assertEquals(listOf("demo"), store.list().map { it.id })
        assertEquals(bundle, store.get("demo"))

        val updated = bundle.copy(account = bundle.account.copy(label = "Updated"))
        store.update("demo", updated)
        assertEquals("Updated", store.get("demo")?.account?.label)

        store.delete("demo")
        assertNull(store.get("demo"))
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun `duplicate create fails`() {
        store.create(sampleBundle())

        assertFailsWith<IllegalArgumentException> {
            store.create(sampleBundle())
        }
    }

    @Test
    fun `export and import round trip`() {
        val bundle = sampleBundle()
        store.create(bundle)

        val bytes = store.exportBundle("demo")
        val second = FileAccountStore(temp.resolve("second"))
        val imported = second.importBundle(bytes)

        assertEquals(bundle, imported)
        assertEquals(bundle, second.get("demo"))
    }

    @Test
    fun `export is deterministic`() {
        store.create(sampleBundle())

        assertContentEquals(store.exportBundle("demo"), store.exportBundle("demo"))
    }

    @Test
    fun `canonical yaml uses english keys`() {
        val bundle = sampleBundle().let {
            it.copy(
                account = it.account.copy(
                    recipe = Recipe(stacking = listOf(Stacking(target = "screen", card = "lower-third"))),
                ),
            )
        }
        store.create(bundle)

        val accountYaml = Files.readString(temp.resolve("accounts/demo/account.yml"))
        assertTrue(accountYaml.contains("voice:"))
        assertTrue(accountYaml.contains("recipe:"))
        assertTrue(accountYaml.contains("band:"))
        assertTrue(accountYaml.contains("publication:"))
        assertTrue(accountYaml.contains("theme:"))
        assertTrue(accountYaml.contains("stacking:"))
        assertTrue(accountYaml.contains("style:"))
        assertTrue(accountYaml.contains("target:"))
        assertTrue(accountYaml.contains("status: \"active\""))
        assertFalse(accountYaml.contains("voz:"))
        assertFalse(accountYaml.contains("receta:"))
        assertFalse(accountYaml.contains("banda:"))
        assertFalse(accountYaml.contains("publicacion:"))
        assertFalse(accountYaml.contains("tema:"))
        assertFalse(accountYaml.contains("apilar:"))
        assertFalse(accountYaml.contains("estilo:"))

        val bibleYaml = Files.readString(temp.resolve("accounts/demo/bible.yml"))
        assertTrue(bibleYaml.contains("max_words:"))
        assertTrue(bibleYaml.contains("average_max:"))
        assertTrue(bibleYaml.contains("preferred_vocab:"))
        assertTrue(bibleYaml.contains("avoided_vocab:"))
        assertTrue(bibleYaml.contains("extra_rules:"))
        assertFalse(bibleYaml.contains("max_palabras:"))
        assertFalse(bibleYaml.contains("promedio_max:"))
        assertFalse(bibleYaml.contains("vocab_preferido:"))
        assertFalse(bibleYaml.contains("vocab_evitar:"))
        assertFalse(bibleYaml.contains("reglas_extra:"))
    }

    @Test
    fun `validate rejects invalid id`() {
        val validation = store.validate(sampleBundle(id = "Bad Id"))

        assertFalse(validation.valid)
        assertTrue(validation.errors.any { it.contains("id must match") })
    }

    @Test
    fun `validate warns when optional blocks are empty`() {
        val validation = store.validate(sampleBundle())

        assertTrue(validation.valid)
        assertTrue(validation.warnings.any { it.contains("publication") })
    }

    @Test
    fun `import rejects a zip entry over the size limit`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("account.yml"))
            zip.write(ByteArray(6 * 1024 * 1024) { 'a'.code.toByte() })
            zip.closeEntry()
        }

        val error = assertFailsWith<IllegalArgumentException> { store.importBundle(out.toByteArray()) }
        assertTrue(error.message.orEmpty().contains("too large"), "message: ${error.message}")
    }

    @Test
    fun `import rejects a zip with too many entries`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            repeat(300) { index ->
                zip.putNextEntry(ZipEntry("series/s$index.yml"))
                zip.write("x".toByteArray())
                zip.closeEntry()
            }
        }

        val error = assertFailsWith<IllegalArgumentException> { store.importBundle(out.toByteArray()) }
        assertTrue(error.message.orEmpty().contains("too many"), "message: ${error.message}")
    }

    private fun sampleBundle(id: String = "demo"): AccountBundle = AccountBundle(
        account = Account(
            id = id,
            label = "Demo",
            seed = "#112233",
            variant = "neutral",
            voiceId = "em_alex",
        ),
        bible = StyleBible(
            account = id,
            name = "Demo",
            tone = "direct",
            treatment = "clean",
        ),
        series = listOf(
            Series(
                account = id,
                id = "serie",
                name = "Serie",
                premise = "Premise",
            ),
        ),
    )
}
