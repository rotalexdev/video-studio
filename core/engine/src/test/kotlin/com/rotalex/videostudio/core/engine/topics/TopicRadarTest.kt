package com.rotalex.videostudio.core.engine.topics

import com.rotalex.videostudio.core.domain.RadarTopicIdea
import com.rotalex.videostudio.core.engine.verify.SearchProvider
import com.rotalex.videostudio.core.engine.verify.SearchResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TopicRadarTest {

    private val radar = TopicRadar(SearchProvider { _, _ -> emptyList() })

    @Test
    fun `score sums the legacy hook heuristics`() {
        // digit + question + hook word + study word + 2026 = 3+2+2+2+1 = 10.
        assertEquals(
            10,
            radar.scoreIdea("¿Por qué el 92% abandona en 2026?", "un estudio con datos del habito"),
        )
        // Long title and reddit penalties: -2 -2 on a plain title.
        assertEquals(-4, radar.scoreIdea("Is this the " + "x".repeat(120), ""))
        assertEquals(-2, radar.scoreIdea("nota de reddit sobre habitos", "sin senales"))
        // Plain title without signals scores zero.
        assertEquals(0, radar.scoreIdea("una nota tranquila sobre constancia", "texto sereno"))
    }

    @Test
    fun `dedupe drops jaccard and difflib near duplicates keeping order`() {
        val ideas = listOf(
            RadarTopicIdea(title = "el habito de madrugar cambia tu energia por completo", account = "acc-a"),
            RadarTopicIdea(title = "el habito de madrugar cambia tu energia", account = "acc-a"),
            RadarTopicIdea(title = "cocina facil para principiantes ocupados", account = "acc-b"),
        )

        val deduped = radar.dedupe(ideas)

        assertEquals(2, deduped.size)
        assertEquals("el habito de madrugar cambia tu energia por completo", deduped[0].title)
        assertEquals("cocina facil para principiantes ocupados", deduped[1].title)
    }

    @Test
    fun `runQueries searches per account then generales counts and sorts`() {
        val provider = SearchProvider { query, _ ->
            when (query) {
                "q-a1" -> listOf(
                    SearchResult(title = "titulo simple", url = "https://a.example/1", snippet = "snip"),
                )
                "q-a2" -> listOf(
                    SearchResult(title = "¿Por qué el 92% abandona en 2026?", url = "https://a.example/2", snippet = "estudio con datos"),
                )
                "q-gen" -> listOf(
                    SearchResult(title = "otra nota general", url = "https://g.example/1", snippet = ""),
                )
                else -> emptyList()
            }
        }
        val topicRadar = TopicRadar(provider)

        val (ideas, searches) = topicRadar.runQueries(
            queriesByAccount = mapOf("acc-a" to listOf("q-a1", "q-a2")),
            generalQueries = listOf("q-gen"),
        )

        assertEquals(3, searches)
        assertEquals(3, ideas.size)
        assertEquals("acc-a", ideas.first().account)
        assertEquals(10, ideas.first().score)
        assertEquals("(general)", ideas.last().account)
    }

    @Test
    fun `cleanTitle trims functional stopword tails`() {
        assertEquals("como hacer pan en casa…", radar.cleanTitle("como hacer pan en casa de la"))
        assertEquals("titulo limpio", radar.cleanTitle("titulo limpio"))
        assertEquals("pan…", radar.cleanTitle("pan con,"))
    }

    @Test
    fun `domainOf extracts the longest clean content run`() {
        // "de" is a functional stopword and breaks the run: the best
        // clean run is [madrugar, funciona].
        assertEquals(
            "madrugar funciona",
            radar.domainOf("¿El hábito de madrugar funciona de verdad?"),
        )
        assertEquals(null, radar.domainOf("2026 nunca mas"))
        assertEquals(null, radar.domainOf("de la en que"))
    }

    @Test
    fun `hookWithNumber strips leading dates and truncates long sentences`() {
        assertEquals(
            "El 92% abandona en la primera semana.",
            radar.hookWithNumber("Ene 3, 2026 — El 92% abandona en la primera semana. Otro texto."),
        )
        assertEquals(null, radar.hookWithNumber("sin numeros en esta frase larga de relleno"))
    }

    @Test
    fun `brief lines carry format skeleton hooks and source`() {
        val idea = RadarTopicIdea(
            title = "El hábito de madrugar funciona de verdad",
            snippet = "El 92% abandona en la primera semana segun el estudio.",
            url = "https://example.com/nota",
            host = "example.com",
            account = "estoico_diario",
        )

        val lines = radar.briefLines(idea, "estoico_diario", "calmo", index = 1)!!

        assertTrue(lines.any { it.contains("Brief:") }, lines.toString())
        assertTrue(lines.any { it.contains("tone: calmo") }, lines.toString())
        assertTrue(lines.any { it.contains("format suggested: story-turn") }, lines.toString())
        assertTrue(lines.any { it.contains("skeleton:") && it.contains("giro") }, lines.toString())
        assertTrue(lines.any { it.contains("possible hook A") }, lines.toString())
        assertTrue(lines.any { it.contains("https://example.com/nota") }, lines.toString())
        assertEquals(null, radar.briefLines(idea, "cuenta-inventada", "", 0))
    }

    @Test
    fun `renderReport includes ranking and briefs only when asked`() {
        val ideas = listOf(
            RadarTopicIdea(title = "El hábito de madrugar funciona", account = "estoico_diario", score = 9),
            RadarTopicIdea(title = "otra idea general", account = "(general)", score = 1),
        )
        val queries = mapOf("estoico_diario" to listOf("q"))

        val withBriefs = radar.renderReport("2026-12-12", ideas, 3, queries, mapOf("estoico_diario" to "calmo"), includeBriefs = true)
        assertTrue(withBriefs.contains("# Topic radar — snapshot 2026-12-12"), withBriefs)
        assertTrue(withBriefs.contains("| 9 | estoico_diario |"), withBriefs)
        assertTrue(withBriefs.contains("### Brief:"), withBriefs)

        val without = radar.renderReport("2026-12-12", ideas, 3, queries, emptyMap(), includeBriefs = false)
        assertTrue(!without.contains("### Brief:"), without)
    }
}
