package com.rotalex.videostudio.core.engine.ab

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.WordEntry
import com.rotalex.videostudio.core.domain.WordList
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class AbHookPlannerTest {

    @TempDir
    lateinit var root: Path

    private fun wordList() = WordList(
        entries = listOf(
            WordEntry(category = "test", severity = "blocking", term = "palabraprohibida", replacement = ""),
            WordEntry(category = "test", severity = "soft", term = "molesta", replacement = ""),
        ),
        whitelistByAccount = mapOf("acc-a" to listOf("palabraprohibida")),
    )

    private val planner = AbHookPlanner(wordList())

    private fun script(
        slug: String,
        account: String,
        hook: String,
        style: String = "story-turn",
    ) = HookScriptInput(
        slug = slug,
        account = account,
        fileName = "guion-$slug.yaml",
        script = Script(
            style = style,
            account = account,
            topic = "tema de $slug",
            beats = listOf(
                Beat(id = "b1", role = "hook", tIn = 0.0, tOut = 2.0, voice = hook),
                Beat(id = "b2", role = "dato", tIn = 2.0, tOut = 5.0, voice = "cuerpo"),
            ),
        ),
    )

    private fun bible(maxWords: Int? = 18) = HookBibleInput(
        forbiddenPhrases = listOf("frase prohibida"),
        avoidedVocab = listOf("vocabularioevitado", "tóxico"),
        maxWords = maxWords,
    )

    @Test
    fun `check combines word filter bible phrases vocab and length`() {
        val clean = planner.check("un hook limpio y corto", "acc-a", bible())
        assertTrue(clean.ok, clean.toString())
        assertEquals(5, clean.words)

        val whitelisted = planner.check("esto tiene palabraprohibida adentro", "acc-a", bible())
        assertTrue(whitelisted.blockingTerms.isEmpty(), whitelisted.toString())
        assertTrue(whitelisted.ok)

        val blocked = planner.check("esto tiene palabraprohibida adentro", "acc-b", bible())
        assertEquals(listOf("palabraprohibida"), blocked.blockingTerms)
        assertFalse(blocked.ok)

        val softOnly = planner.check("una palabra molesta leve", "acc-b", bible())
        assertTrue(softOnly.blockingTerms.isEmpty(), softOnly.toString())
        assertTrue(softOnly.ok)

        val phrase = planner.check("dice la frase prohibida textual", "acc-a", bible())
        assertEquals(listOf("frase prohibida"), phrase.forbiddenPhrases)
        assertFalse(phrase.ok)

        // Accents normalize away on both sides.
        val vocab = planner.check("un texto tóxico aqui", "acc-a", bible())
        assertEquals(listOf("tóxico"), vocab.avoidedVocab)
        assertFalse(vocab.ok)

        val long = planner.check("uno dos tres cuatro cinco", "acc-a", bible(maxWords = 4))
        assertFalse(long.lengthOk)
        assertFalse(long.ok)

        val fallback = planner.check("uno dos tres", "acc-a", bible(maxWords = null))
        assertTrue(fallback.lengthOk)
    }

    @Test
    fun `candidates prefer own account then cross voice flagged`() {
        val scripts = listOf(
            script("a1-acc-a", "acc-a", "hook original uno"),
            script("a2-acc-a", "acc-a", "hook propio dos"),
            script("a3-acc-a", "acc-a", "hook propio tres"),
            script("b1-acc-b", "acc-b", "hook cruzado cuatro"),
        )

        val (experiments, findings) = planner.plan(scripts) { bible() }

        val first = experiments.first { it.slug == "a1-acc-a" }
        assertEquals(2, first.variants.size)
        assertEquals(listOf("a2-acc-a", "a3-acc-a"), first.variants.map { it.origin })
        assertTrue(first.variants.none { it.crossVoice })

        val cross = experiments.first { it.slug == "a2-acc-a" }
        assertEquals(listOf("a1-acc-a", "a3-acc-a"), cross.variants.map { it.origin })

        // acc-b only has one script: its variants must come from acc-a, flagged.
        val fromB = experiments.first { it.slug == "b1-acc-b" }
        assertEquals(2, fromB.variants.size)
        assertTrue(fromB.variants.all { it.crossVoice })
        assertTrue(findings.any { it.rule == "AB1-cruza-voz" && it.detail.contains("b1-acc-b") })
    }

    @Test
    fun `invalid and duplicate hooks are skipped deterministically`() {
        val scripts = listOf(
            script("a1-acc-a", "acc-a", "hook original"),
            script("a2-acc-a", "acc-a", "hook repetido valido"),
            script("a3-acc-a", "acc-a", "hook repetido valido"),
            script("a4-acc-a", "acc-a", "tiene palabraprohibida prohibida"),
            script("a5-acc-a", "acc-a", "uno dos tres cuatro cinco seis siete ocho"),
        )

        val (experiments, _) = planner.plan(scripts) { account ->
            if (account == "acc-a") bible(maxWords = 6) else bible()
        }

        // For acc-a the whitelisted blocking term passes, but the long
        // hook (8 words > 6) is rejected; dedup keeps one "repetido".
        val first = experiments.first { it.slug == "a1-acc-a" }
        assertEquals(
            listOf("a2-acc-a", "a4-acc-a"),
            first.variants.map { it.origin },
        )
    }

    @Test
    fun `script without valid pool warns AB2`() {
        val scripts = listOf(
            script("solo-acc-a", "acc-a", "hook unico"),
            script("roto-acc-a", "acc-a", "tiene palabraprohibida y frase prohibida juntas"),
        )

        val (experiments, findings) = planner.plan(scripts) { account ->
            // acc-b style bible for everyone: blocking term hits.
            if (account == "acc-a") bible() else bible()
        }

        // acc-a whitelists palabraprohibida but the forbidden phrase blocks.
        val solo = experiments.first { it.slug == "solo-acc-a" }
        assertTrue(solo.variants.isEmpty(), solo.toString())
        assertTrue(findings.any { it.rule == "AB2-sin-pool" && it.detail.contains("solo-acc-a") })
    }

    @Test
    fun `variant yaml replaces the first beat voice and declares the experiment`() {
        val source = script("uno-acc-a", "acc-a", "hook original").script
        val variant = com.rotalex.videostudio.core.domain.AbHookVariant(
            text = "hook variante nuevo",
            origin = "dos-acc-a",
            crossVoice = false,
            checks = com.rotalex.videostudio.core.domain.AbHookCheck(),
        )

        val yaml = planner.variantScriptYaml(source, "uno-acc-a", 1, variant)

        // The strict legacy reader does not know the `ab` block; the
        // variant file is consumed by the legacy farm tooling, so we
        // pin the emitted shape textually instead of round-tripping.
        assertTrue(yaml.contains("estilo: \"story-turn\""), yaml)
        assertTrue(yaml.contains("cuenta: \"acc-a\""), yaml)
        assertTrue(yaml.contains("voz: \"hook variante nuevo\""), yaml)
        assertTrue(yaml.contains("voz: \"cuerpo\""), yaml)
        assertTrue(yaml.contains("experimento: \"uno-acc-a\""), yaml)
        assertTrue(yaml.contains("hook_origen: \"dos-acc-a\""), yaml)
        assertTrue(yaml.contains("hook_texto: \"hook variante nuevo\""), yaml)
    }

    @Test
    fun `variant file names follow the legacy pattern`() {
        assertEquals(
            "guion-tema_acc-a-ab2.yaml",
            planner.variantFileName("guion-tema_acc-a.yaml", 2),
        )
        assertEquals(
            "guion-x-ab1.yaml",
            planner.variantFileName("guion-x.yml", 1),
        )
    }

    @Test
    fun `legacy bible reads phrases vocab and word limit`() {
        val biblias = root.resolve("fabrica-guiones/biblias")
        Files.createDirectories(biblias)
        Files.writeString(
            biblias.resolve("acc-a.yml"),
            """
            frases_prohibidas: ["frase prohibida"]
            vocab_evitado: ["tóxico"]
            max_palabras: 12
            """.trimIndent(),
        )

        val bible = planner.readLegacyBible(root, "acc-a")!!
        assertEquals(listOf("frase prohibida"), bible.forbiddenPhrases)
        assertEquals(listOf("tóxico"), bible.avoidedVocab)
        assertEquals(12, bible.maxWords)
        assertEquals(null, planner.readLegacyBible(root, "ghost"))
    }

    @Test
    fun `report counts scripts variants and warnings`() {
        val scripts = listOf(
            script("a1-acc-a", "acc-a", "hook uno"),
            script("a2-acc-a", "acc-a", "hook dos"),
            script("b1-acc-b", "acc-b", "hook tres"),
        )
        val report = planner.report(scripts) { bible() }
        assertEquals(3, report.summary.scripts)
        assertEquals(3, report.summary.withVariants)
        assertEquals(6, report.summary.totalVariants)
        assertTrue(report.findings.any { it.rule == "AB1-cruza-voz" })
    }
}
