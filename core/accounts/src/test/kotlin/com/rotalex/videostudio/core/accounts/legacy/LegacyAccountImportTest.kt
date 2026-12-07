package com.rotalex.videostudio.core.accounts.legacy

import com.rotalex.videostudio.core.accounts.FileAccountStore
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class LegacyAccountImportTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `imports the legacy three accounts with english keys`() {
        val store = FileAccountStore(temp.resolve("workspace"))

        val result = store.importLegacy(legacyPayload())

        assertEquals(
            listOf("estoico_diario", "mentalidad_feroz", "riqueza_mental"),
            result.accounts.map { it.account.id }.sorted(),
        )
        assertTrue(result.warnings.any { it.contains("bio_por_cuenta") })

        val feroz = assertNotNull(store.get("mentalidad_feroz"))
        assertEquals("mentalidad_feroz", feroz.account.label)
        assertEquals("#C62828", feroz.account.seed)
        assertEquals("vibrant", feroz.account.variant)
        assertEquals("directo, rojo vibrante", feroz.account.personality)
        assertEquals("em_alex", feroz.account.voiceId)
        assertEquals("feroz", feroz.account.recipe.name)
        assertEquals(0, feroz.account.recipe.theme.contrast)
        assertEquals(false, feroz.account.recipe.theme.dark)
        assertEquals(0.33, feroz.account.recipe.retiming.gapS)
        assertEquals(0.6, feroz.account.recipe.retiming.hookPlusS)
        assertEquals(0.9, feroz.account.recipe.retiming.ctaPlusS)
        assertEquals(1, feroz.account.recipe.stacking.size)
        assertEquals("dato", feroz.account.recipe.stacking.single().target)
        assertEquals("emphasis/spotlight-dim", feroz.account.recipe.stacking.single().card)
        assertEquals("0.55", feroz.account.recipe.stacking.single().params["radius"])
        assertEquals("0.45", feroz.account.recipe.stacking.single().params["dim"])
        assertEquals("percusion", feroz.account.band.style)
        assertEquals(-18.0, feroz.account.band.gainDb)
        assertEquals(-4.0, feroz.account.band.duckDb)
        assertEquals(-12.0, feroz.account.band.sfxDb)
        assertEquals(listOf("hook", "cta"), feroz.account.band.sfx)
        assertEquals("07:30", assertNotNull(feroz.account.publication).schedule)
        assertEquals("directo y desafiante", feroz.account.publication?.captionTone)
        assertEquals(5, feroz.account.publication?.hashtags?.size)
        assertEquals("mentalidadferoz", feroz.account.publication?.hashtags?.first())

        assertEquals("mentalidad_feroz", feroz.bible.account)
        assertEquals("feroz", feroz.bible.name)
        assertTrue(feroz.bible.tone.startsWith("directo"))
        assertEquals("voseo", feroz.bible.treatment)
        assertEquals(18, feroz.bible.maxWords)
        assertEquals(12, feroz.bible.averageMax)
        assertTrue(feroz.bible.preferredVocab.contains("estructura"))
        assertTrue(feroz.bible.avoidedVocab.contains("suerte"))
        assertTrue(feroz.bible.forbiddenPhrases.contains("hola"))
        assertTrue(feroz.bible.ctaPatterns.contains("aplica"))
        assertEquals(true, feroz.bible.numbersRequireData)
        assertEquals(false, feroz.bible.requireNumberSource)
        assertTrue(feroz.bible.notes.orEmpty().contains("El hook"))

        val estoico = assertNotNull(store.get("estoico_diario"))
        assertEquals("estoico_diario", estoico.bible.account)
        assertEquals("12:00", assertNotNull(estoico.account.publication).schedule)
        assertEquals("1.08", estoico.account.recipe.stacking.single().params["to"])
        assertEquals("pad", estoico.account.band.style)
        assertEquals(1, estoico.series.size)

        val riqueza = assertNotNull(store.get("riqueza_mental"))
        assertEquals("riqueza_mental", riqueza.bible.account)
        assertEquals("18:30", assertNotNull(riqueza.account.publication).schedule)
        assertEquals("5.4", riqueza.account.recipe.stacking.single().params["size"])
        assertEquals("piano", riqueza.account.band.style)
        assertEquals(1, riqueza.series.size)

        assertEquals(1, feroz.series.size)
        val series = feroz.series.single()
        assertEquals("la-estructura-paga", series.id)
        assertEquals("La estructura paga", series.name)
        assertTrue(series.premise.contains("Cada episodio"))
        assertEquals(3, series.episodes.size)
        assertEquals("1", series.episodes[0].id)
        assertEquals("La motivación no paga facturas", series.episodes[0].title)
        assertTrue(series.episodes[0].angle.orEmpty().contains("El mito"))
        assertEquals("guiones/myth-tear-feroz.yaml", series.episodes[0].scriptPath)
        assertEquals("method-steps", series.episodes[2].suggestedStyle)

        val accountYaml = Files.readString(
            temp.resolve("workspace/accounts/mentalidad_feroz/account.yml"),
        )
        assertTrue(accountYaml.contains("voice:"))
        assertTrue(accountYaml.contains("personality:"))
        assertTrue(accountYaml.contains("recipe:"))
        assertTrue(accountYaml.contains("band:"))
        assertTrue(accountYaml.contains("publication:"))
        assertFalse(accountYaml.contains("voz:"))
        assertFalse(accountYaml.contains("receta:"))
        assertFalse(accountYaml.contains("banda:"))
        assertFalse(accountYaml.contains("publicacion:"))

        val bibleYaml = Files.readString(
            temp.resolve("workspace/accounts/mentalidad_feroz/bible.yml"),
        )
        assertTrue(bibleYaml.contains("max_words:"))
        assertTrue(bibleYaml.contains("forbidden_phrases:"))
        assertTrue(bibleYaml.contains("cta_patterns:"))
        assertTrue(bibleYaml.contains("numbers_require_data:"))
        assertFalse(bibleYaml.contains("max_palabras:"))
        assertFalse(bibleYaml.contains("frases_prohibidas:"))

        val seriesYaml = Files.readString(
            temp.resolve("workspace/accounts/mentalidad_feroz/series/la-estructura-paga.yml"),
        )
        assertTrue(seriesYaml.contains("script_path:"))
        assertTrue(seriesYaml.contains("suggested_style:"))
        assertTrue(seriesYaml.contains("angle:"))
    }

    @Test
    fun `import requires force to replace an existing account`() {
        val store = FileAccountStore(temp.resolve("workspace"))
        store.importLegacy(legacyPayload())

        assertFailsWith<IllegalArgumentException> {
            store.importLegacy(legacyPayload())
        }

        val result = store.importLegacy(legacyPayload(), force = true)
        assertEquals(3, result.accounts.size)
        assertEquals(3, store.list().size)
    }

    @Test
    fun `invalid payload writes nothing`() {
        val store = FileAccountStore(temp.resolve("workspace"))
        val incomplete = temp.resolve("legacy-incomplete")
        Files.createDirectories(incomplete)
        Files.copy(legacyPayload().resolve("cuentas.yml"), incomplete.resolve("cuentas.yml"))

        assertFailsWith<IllegalArgumentException> {
            store.importLegacy(incomplete)
        }
        assertTrue(store.list().isEmpty())
    }

    private fun legacyPayload(): Path =
        Path.of(javaClass.getResource("/legacy")!!.toURI())
}
