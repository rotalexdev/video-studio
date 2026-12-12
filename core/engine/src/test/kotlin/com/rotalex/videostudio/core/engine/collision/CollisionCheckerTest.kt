package com.rotalex.videostudio.core.engine.collision

import com.rotalex.videostudio.core.domain.Script
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CollisionCheckerTest {

    private val checker = CollisionChecker()

    private fun script(
        slug: String,
        account: String,
        topic: String,
        hookVoice: String,
        hookOnText: String = "",
        body: String = "",
    ) = CollisionScriptInput(
        slug = slug,
        account = account,
        script = Script(
            style = "story-turn",
            account = account,
            topic = topic,
            beats = listOf(
                com.rotalex.videostudio.core.domain.Beat(
                    id = "b1", role = "hook", tIn = 0.0, tOut = 2.0,
                    voice = hookVoice, onText = hookOnText,
                ),
                com.rotalex.videostudio.core.domain.Beat(
                    id = "b2", role = "dato", tIn = 2.0, tOut = 5.0, voice = body,
                ),
            ).filter { it.voice.isNotEmpty() || it.id == "b1" },
        ),
    )

    private fun habitos(slug: String, account: String) = script(
        slug = slug,
        account = account,
        topic = "habitos diarios",
        hookVoice = "el habito diario cambia todo",
        hookOnText = "titulo uno",
        body = "contenido principal sobre constancia y energia",
    )

    @Test
    fun `identical scripts clash via redaccion at sim 1`() {
        val report = checker.check(
            listOf(habitos("uno-acc-a", "acc-a"), habitos("dos-acc-b", "acc-b")),
        )

        assertEquals(1, report.pairs.size)
        val pair = report.pairs.single()
        assertEquals(1.0, pair.sim)
        assertEquals("redaccion", pair.via)
        assertEquals(1, report.clashes.size)
        assertEquals("acc-a", pair.accountA)
        assertEquals("acc-b", pair.accountB)
    }

    @Test
    fun `shared hook alone clashes via hook metric`() {
        val twin = script(
            slug = "gemelo-acc-b",
            account = "acc-b",
            topic = "astronomia planetaria telescopios distantes",
            hookVoice = "el habito diario cambia todo",
            hookOnText = "titulo uno",
            body = "orbitas planetarias y gravedad lunar profunda",
        )

        val report = checker.check(listOf(habitos("uno-acc-a", "acc-a"), twin))

        val pair = report.pairs.single()
        assertEquals("hook", pair.via)
        assertEquals(1.0, pair.sim)
        assertEquals(1, report.clashes.size)
    }

    @Test
    fun `unrelated scripts stay below the clash threshold`() {
        val astronomy = script(
            slug = "astro-acc-b",
            account = "acc-b",
            topic = "astronomia planetaria telescopios",
            hookVoice = "los telescopios revelan planetas distantes orbitando estrellas",
            body = "gravedad lunar y mareas oceanicas en detalle extenso sobre satelites naturales",
        )

        val report = checker.check(listOf(habitos("uno-acc-a", "acc-a"), astronomy))

        assertTrue(report.clashes.isEmpty(), report.pairs.toString())
        assertTrue(report.pairs.single().sim < 0.55, report.pairs.toString())
    }

    @Test
    fun `custom thresholds move pairs between warnings and clashes`() {
        val scripts = listOf(habitos("uno-acc-a", "acc-a"), habitos("dos-acc-b", "acc-b"))

        val lifted = checker.check(scripts, warningThreshold = 0.42, clashThreshold = 1.1)

        assertTrue(lifted.clashes.isEmpty())
        assertEquals(1, lifted.warnings.size)
    }

    @Test
    fun `pairs sort by descending similarity`() {
        val astronomy = script(
            slug = "astro-acc-b",
            account = "acc-b",
            topic = "astronomia planetaria telescopios distantes",
            hookVoice = "los telescopios revelan planetas distantes",
            body = "orbitas y gravedad lunar en detalle",
        )
        val report = checker.check(
            listOf(
                habitos("uno-acc-a", "acc-a"),
                habitos("dos-acc-a", "acc-a"),
                astronomy,
            ),
        )

        assertEquals(3, report.pairs.size)
        assertEquals(1.0, report.pairs.first().sim)
        assertEquals("uno-acc-a", report.pairs.first().a)
        assertEquals("dos-acc-a", report.pairs.first().b)
        assertTrue(
            report.pairs.zipWithNext().all { (x, y) -> x.sim >= y.sim },
            report.pairs.toString(),
        )
    }

    @Test
    fun `jaccard handles empty sets`() {
        assertEquals(0.0, CollisionChecker.jaccard(emptySet(), setOf("a")))
        assertEquals(1.0 / 3.0, CollisionChecker.jaccard(setOf("a", "b"), setOf("b", "c")))
    }
}
