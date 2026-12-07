package com.rotalex.videostudio.core.engine.script

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.BibleCheck
import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.StyleBible
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BibleLintTest {
    @TempDir
    lateinit var temp: Path

    private val linter = BibleLinter()

    @Test
    fun `clean script passes all nine checks`() {
        val checks = linter.lint(validScript(), validBible())

        assertEquals(9, checks.size)
        assertTrue(checks.all { it.ok }, "$checks")
    }

    @Test
    fun `greeting hook fails hook_sin_saludo`() {
        val script = withBeat(0) { it.copy(voice = "Hola, bienvenidos a otro día.") }

        assertFalse(check(linter.lint(script, validBible()), "hook_sin_saludo").ok)
    }

    @Test
    fun `forbidden phrase fails frases_prohibidas`() {
        val script = withBeat(1) { it.copy(voice = "La estructura, obviamente, sostiene el plan.") }

        val check = check(linter.lint(script, validBible()), "frases_prohibidas")
        assertFalse(check.ok)
        assertTrue(check.detail.contains("obviamente"))
        assertTrue(check.detail.contains("segundo"))
    }

    @Test
    fun `avoided vocabulary fails vocab_evitado`() {
        val script = withBeat(1) { it.copy(voice = "El grind diario sostiene el plan.") }

        val check = check(linter.lint(script, validBible()), "vocab_evitado")
        assertFalse(check.ok)
        assertTrue(check.detail.contains("grind"))
    }

    @Test
    fun `tuteo under voseo fails tuteo and is not applicable otherwise`() {
        val script = withBeat(1) { it.copy(voice = "Tú tienes que hacerlo así.") }

        assertFalse(check(linter.lint(script, validBible()), "tuteo").ok)

        val notApplicable = check(
            linter.lint(script, validBible().copy(treatment = "usted")),
            "tuteo",
        )
        assertTrue(notApplicable.ok)
        assertEquals("(n/a)", notApplicable.detail)
    }

    @Test
    fun `sentence over max words fails frase_larga`() {
        val checks = linter.lint(validScript(), validBible().copy(maxWords = 3))

        val check = check(checks, "frase_larga")
        assertFalse(check.ok)
        assertTrue(check.detail.contains("hook: 6 words"))
    }

    @Test
    fun `average over the limit fails promedio_alto`() {
        val bible = validBible().copy(maxWords = 99, averageMax = 2)

        val check = check(linter.lint(validScript(), bible), "promedio_alto")

        assertFalse(check.ok)
        assertEquals("average 6.7 (max 2)", check.detail)
    }

    @Test
    fun `cta without an account pattern fails cta_debil`() {
        val script = withBeat(2) { it.copy(voice = "Una oración para cerrar el tema de hoy.") }

        assertFalse(check(linter.lint(script, validBible()), "cta_debil").ok)
    }

    @Test
    fun `data beat without a number fails dato_sin_numero`() {
        val bible = validBible().copy(numbersRequireData = true)
        val script = withBeat(1) {
            it.copy(role = "El dato duro", voice = "La adherencia sube con el tiempo.")
        }
        val withNumber = withBeat(1) {
            it.copy(role = "El dato duro", voice = "9 de cada 10 personas lo logran.")
        }

        assertFalse(check(linter.lint(script, bible), "dato_sin_numero").ok)
        assertTrue(check(linter.lint(withNumber, bible), "dato_sin_numero").ok)
    }

    @Test
    fun `claim without a source fails numero_sin_origen`() {
        val bible = validBible().copy(requireNumberSource = true)
        val script = withBeat(1) { it.copy(voice = "9 de cada 10 personas lo logran así.") }
        val sourced = withBeat(1) {
            it.copy(voice = "9 de cada 10 personas lo logran, según nuestra encuesta del canal.")
        }

        assertFalse(check(linter.lint(script, bible), "numero_sin_origen").ok)
        assertTrue(check(linter.lint(sourced, bible), "numero_sin_origen").ok)
    }

    @Test
    fun `script without beats fails the beats check`() {
        val checks = linter.lint(validScript().copy(beats = emptyList()), validBible())

        assertEquals(listOf("beats"), checks.map { it.check })
        assertFalse(checks.single().ok)
    }

    @Test
    fun `service reports unknown accounts and filters by account`() {
        val store = FileAccountStore(temp.resolve("ws"))
        store.create(AccountBundle(account = Account(id = "demo", label = "Demo", seed = "1", variant = "v", voiceId = "em_alex"), bible = validBible()))
        val service = BibleLintService(store)
        val known = validScript()
        val unknown = validScript().copy(account = "ghost")

        val all = service.lint(listOf("known" to known, "unknown" to unknown))
        assertEquals(2, all.size)
        val ghost = all.first { it.slug == "unknown" }
        assertEquals(listOf("account"), ghost.failures)
        assertFalse(ghost.checks.single().ok)

        val filtered = service.lint(listOf("known" to known, "unknown" to unknown), accountId = "demo")
        assertEquals(listOf("known"), filtered.map { it.slug })
        assertTrue(filtered.single().failures.isEmpty())
    }

    @Test
    fun `slugOf matches the legacy rule`() {
        assertEquals("concept-drop-mental", BibleLintService.slugOf("guion-concept-drop-riqueza_mental.yaml"))
        assertEquals("stat-rush-feroz", BibleLintService.slugOf("guion-stat-rush-mentalidad_feroz.yaml"))
        assertEquals("story-turn-diario", BibleLintService.slugOf("guion-story-turn-estoico_diario.yaml"))
    }

    @Test
    fun `the six official scripts match the legacy report`() {
        val root = temp.resolve("ws")
        val store = FileAccountStore(root)
        val legacyDir = Path.of(assertNotNull(javaClass.getResource("/legacy")).toURI())
        val imported = store.importLegacy(legacyDir)
        assertEquals(3, imported.accounts.size)

        val scriptsDir = Path.of(assertNotNull(javaClass.getResource("/scripts")).toURI())
        val files = Files.list(scriptsDir).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".yaml") }.sorted().toList()
        }
        assertEquals(6, files.size)

        val reader = LegacyScriptReader()
        val pairs = files.map { BibleLintService.slugOf(it.fileName.toString()) to reader.read(it) }
        val reports = BibleLintService(store).lint(pairs)

        assertEquals(6, reports.size)
        assertTrue(reports.all { it.failures.isEmpty() }, "$reports")
        assertEquals(54, reports.sumOf { it.checks.size })
        val averages = reports.associate { it.slug to check(it.checks, "promedio_alto").detail }
        assertEquals(
            mapOf(
                "concept-drop-mental" to "average 6.6 (max 12)",
                "method-steps-diario" to "average 6.1 (max 12)",
                "myth-tear-feroz" to "average 9.3 (max 12)",
                "objection-chat-mental" to "average 8.4 (max 12)",
                "stat-rush-feroz" to "average 10.1 (max 12)",
                "story-turn-diario" to "average 7.7 (max 12)",
            ),
            averages,
        )

        val onlyFeroz = BibleLintService(store).lint(pairs, accountId = "mentalidad_feroz")
        assertEquals(setOf("myth-tear-feroz", "stat-rush-feroz"), onlyFeroz.map { it.slug }.toSet())
    }

    private fun check(checks: List<BibleCheck>, id: String): BibleCheck =
        assertNotNull(checks.firstOrNull { it.check == id }, "missing check $id")

    private fun withBeat(index: Int, transform: (Beat) -> Beat): Script {
        val base = validScript()
        return base.copy(beats = base.beats.mapIndexed { i, beat -> if (i == index) transform(beat) else beat })
    }

    private fun validBible(): StyleBible = StyleBible(
        account = "demo",
        name = "demo",
        treatment = "voseo",
        maxWords = 18,
        averageMax = 12,
        avoidedVocab = listOf("grind"),
        forbiddenPhrases = listOf("obviamente"),
        ctaPatterns = listOf("segui"),
    )

    private fun validScript(): Script = Script(
        style = "concept-drop",
        account = "demo",
        duration = 30.0,
        voiceWpm = 155,
        topic = "Tema",
        beats = listOf(
            Beat(id = "hook", role = "Hook", voice = "Hoy arrancamos sin vueltas desde cero."),
            Beat(id = "segundo", role = "Estructura", voice = "La estructura sostiene el plan cuando faltan ganas."),
            Beat(id = "cta", role = "CTA suave", voice = "Si te sirvió, seguí la cuenta."),
        ),
    )
}
