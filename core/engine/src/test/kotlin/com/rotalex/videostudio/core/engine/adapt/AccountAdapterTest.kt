package com.rotalex.videostudio.core.engine.adapt

import com.rotalex.videostudio.core.domain.AdaptationFeasibility
import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.VaultItem
import com.rotalex.videostudio.core.domain.VaultSource
import com.rotalex.videostudio.core.domain.WordEntry
import com.rotalex.videostudio.core.domain.WordList
import com.rotalex.videostudio.core.engine.ab.HookBibleInput
import com.rotalex.videostudio.core.engine.ab.HookScriptInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AccountAdapterTest {

    private fun wordList() = WordList(
        entries = listOf(
            WordEntry(category = "test", severity = "blocking", term = "palabraprohibida", replacement = ""),
        ),
        whitelistByAccount = emptyMap(),
    )

    private val adapter = AccountAdapter(wordList())

    private fun bible() = HookBibleInput(
        forbiddenPhrases = listOf("frase prohibida"),
        avoidedVocab = listOf("tóxico"),
        maxWords = 18,
    )

    private fun ctaItem(text: String, sources: Int, account: String = "acc-b") = VaultItem(
        account = account,
        type = "cta",
        text = text,
        sources = (1..sources).map { VaultSource(slug = "s$it", origin = "auto") },
    )

    private fun script(
        slug: String,
        account: String,
        hook: String,
        cta: String = "cta original",
        extraVoice: String = "",
    ): HookScriptInput {
        val beats = mutableListOf(
            Beat(id = "b1", role = "hook", tIn = 0.0, tOut = 2.0, voice = hook),
        )
        if (extraVoice.isNotEmpty()) {
            beats += Beat(id = "b2", role = "dato", tIn = 2.0, tOut = 5.0, voice = extraVoice)
        }
        beats += Beat(id = "cta", role = "cta", tIn = 5.0, tOut = 7.0, voice = cta)
        return HookScriptInput(
            slug = slug,
            account = account,
            fileName = "guion-$slug.yaml",
            script = Script(style = "story-turn", account = account, topic = "tema", beats = beats),
        )
    }

    @Test
    fun `review flags blocking vocab and phrases with legacy reasons`() {
        val review = adapter.reviewText(
            "texto con palabraprohibida y tóxico y la frase prohibida dentro",
            "acc-b",
            bible(),
        )
        assertEquals(listOf("palabraprohibida"), review.blockingTerms)
        assertEquals(listOf("tóxico"), review.avoidedVocab)
        assertEquals(listOf("frase prohibida"), review.forbiddenPhrases)
        assertEquals(3, review.flags.size)
        assertTrue(review.flags[0].contains("blocking filter (T13)"), review.flags.toString())
        assertTrue(review.flags[1].contains("tóxico"), review.flags.toString())
        assertTrue(review.flags[2].contains("frase prohibida"), review.flags.toString())

        val clean = adapter.reviewText("texto limpio y sereno", "acc-b", bible())
        assertTrue(clean.flags.isEmpty(), clean.toString())
    }

    @Test
    fun `cta of destination picks most sources then normalized text`() {
        val items = listOf(
            ctaItem("cta con dos fuentes", sources = 2),
            ctaItem("cta zeta una fuente", sources = 1),
            ctaItem("cta alfa una fuente", sources = 1),
            ctaItem("cta de otra cuenta", sources = 9, account = "acc-c"),
            VaultItem(account = "acc-b", type = "hook", text = "no es cta", sources = listOf(VaultSource("s", "auto"))),
        )

        assertEquals("cta con dos fuentes", adapter.ctaOfDestination(items, "acc-b")?.text)
        assertEquals(null, adapter.ctaOfDestination(items, "acc-z"))
    }

    @Test
    fun `feasibility verdicts clean needs-review and no-cta`() {
        val scripts = listOf(
            script("uno-acc-a", "acc-a", hook = "hook limpio", cta = "cta uno"),
            script("dos-acc-a", "acc-a", hook = "hook toxica frase prohibida", cta = "cta dos"),
        )
        val vault = listOf(ctaItem("cta destino", sources = 2))

        val rows = adapter.feasibility(scripts, listOf("acc-a", "acc-b"), vault) { bible() }

        assertEquals(2, rows.size)
        val clean = rows.single { it.origin == "uno-acc-a" }
        assertEquals("clean", clean.verdict)
        assertEquals(0, clean.beatsToReview)
        assertTrue(clean.destinationCtaAvailable)
        assertEquals("cta destino", clean.destinationCtaText)

        val dirty = rows.single { it.origin == "dos-acc-a" }
        assertEquals("needs-review", dirty.verdict)
        assertEquals(1, dirty.beatsToReview)

        val noCta = adapter.feasibility(scripts, listOf("acc-a", "acc-b"), emptyList()) { bible() }
        assertTrue(noCta.all { it.verdict == "no-cta-in-vault" && !it.destinationCtaAvailable })
    }

    @Test
    fun `draft yaml replaces cta declares adaptacion and flags beats`() {
        val source = script(
            slug = "uno-acc-a",
            account = "acc-a",
            hook = "hook tóxico feo",
            cta = "cta original",
        )
        val reviews = adapter.reviewBeats(source.script, "acc-b", bible())
        val yaml = adapter.draftYaml(
            source = source.script,
            originSlug = "uno-acc-a",
            destination = "acc-b",
            dateIso = "2026-12-11",
            reviewsByBeat = reviews,
            destinationCta = ctaItem("cta del destino", sources = 3),
        )

        assertTrue(yaml.contains("cuenta: \"acc-b\""), yaml)
        assertTrue(yaml.contains("voz: \"cta del destino\""), yaml)
        assertTrue(yaml.contains("cta_origen: \"vault:acc-b\""), yaml)
        assertTrue(yaml.contains("estado: \"draft-adaptation\""), yaml)
        assertTrue(yaml.contains("origen_slug: \"uno-acc-a\""), yaml)
        assertTrue(yaml.contains("origen_cuenta: \"acc-a\""), yaml)
        assertTrue(yaml.contains("destino: \"acc-b\""), yaml)
        assertTrue(yaml.contains("beats_a_revisar:"), yaml)
        assertTrue(yaml.contains("vocabulary avoided by the bible"), yaml)
        // The clean CTA beat must not be flagged.
        assertTrue(!yaml.contains("cta:") || yaml.contains("voz: \"cta del destino\""), yaml)
    }

    @Test
    fun `draft file name strips the origin account suffix`() {
        assertEquals(
            "guion-tema-acc-b.yaml",
            adapter.draftFileName("guion-tema_acc-a.yaml", "acc-b"),
        )
        assertEquals(
            "guion-tema-acc-b.yaml",
            adapter.draftFileName("guion-tema.yaml", "acc-b"),
        )
    }

    @Test
    fun `blocking verification scans the adapted draft voices`() {
        val adapted = script(
            slug = "uno-acc-a",
            account = "acc-b",
            hook = "hook con palabraprohibida dentro",
            cta = "cta limpio",
        ).script

        val blocking = adapter.blockingTermsOfDraft(adapted, "acc-b")
        assertEquals(listOf("palabraprohibida"), blocking)

        val clean = script(
            slug = "dos-acc-a",
            account = "acc-b",
            hook = "hook limpio",
            cta = "cta limpio",
        ).script
        assertTrue(adapter.blockingTermsOfDraft(clean, "acc-b").isEmpty())
    }

    @Test
    fun `report counts pairs clean needs-review and written drafts`() {
        val report = adapter.report(
            feasibility = listOf(
                AdaptationFeasibility(
                    origin = "a", originAccount = "acc-a", destination = "acc-b",
                    beats = 3, beatsToReview = 0, destinationCtaAvailable = true,
                    destinationCtaText = "cta", verdict = "clean",
                ),
                AdaptationFeasibility(
                    origin = "b", originAccount = "acc-a", destination = "acc-b",
                    beats = 3, beatsToReview = 1, destinationCtaAvailable = true,
                    destinationCtaText = "cta", verdict = "needs-review",
                ),
            ),
            writtenFiles = listOf("adaptaciones/guion-a-acc-b.yaml"),
            findings = listOf(
                com.rotalex.videostudio.core.domain.AdaptationFinding("AVISO", "A3-revision-pendiente", "x"),
            ),
        )
        assertEquals(2, report.summary.pairs)
        assertEquals(1, report.summary.clean)
        assertEquals(1, report.summary.needsReview)
        assertEquals(1, report.summary.written)
        assertEquals(1, report.summary.warnings)
        assertEquals(0, report.summary.fails)
    }
}
