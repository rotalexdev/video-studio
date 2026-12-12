package com.rotalex.videostudio.core.engine.verify

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClaimVerifierTest {

    private fun script(vararg beats: Beat, topic: String = "habitos diarios") = Script(
        style = "story-turn",
        account = "acc-a",
        topic = topic,
        beats = beats.toList(),
    )

    private fun beat(id: String, voice: String, role: String = "dato", onText: String = "") =
        Beat(id = id, role = role, tIn = 0.0, tOut = 3.0, voice = voice, onText = onText)

    @Test
    fun `claims detect percent de-cada multiplier digits and veces patterns`() {
        val script = script(
            beat("b1", "El 92% de las personas abandona a los 30 dias"),
            beat("b2", "Solo 1 de cada 10 lo sostiene en el tiempo"),
            beat("b3", "Esto duplica la retencion habitual del canal"),
            beat("b4", "A los 21 dias el habito ya es automatico"),
            beat("b5", "cuatro veces mas rapido que la media habitual"),
            beat("b6", "una reflexion tranquila sobre la constancia", role = "cierre"),
        )

        val claims = ClaimVerifier(SearchProvider { _, _ -> emptyList() }).claimsOf(script, maxClaims = 6)

        assertEquals(listOf("b1", "b2", "b3", "b4", "b5"), claims.map { it.beatId })
        assertTrue(claims[0].nums.contains("92"), claims[0].nums.toString())
        assertTrue(claims[1].nums.contains("1"), claims[1].nums.toString())
        assertTrue(claims[3].nums.contains("21"), claims[3].nums.toString())
        assertTrue(claims[4].nums.contains("4"), claims[4].nums.toString())
    }

    @Test
    fun `on-text percent alone triggers a claim and joins the numbers`() {
        val script = script(beat("b1", "voz sin numeros visibles", onText = "92%"))
        val claims = ClaimVerifier(SearchProvider { _, _ -> emptyList() }).claimsOf(script, 6)
        assertEquals(1, claims.size)
        assertEquals(listOf("92"), claims[0].nums)
    }

    @Test
    fun `numbersOf maps number words and decimals`() {
        val verifier = ClaimVerifier(SearchProvider { _, _ -> emptyList() })
        val nums = verifier.numbersOf("cuatro veces 3.5 veces dos mitad un decena")
        // "dos" is a number word; "un"/"una"/"mitad" excluded by design... "una" not in map? 'un' is in map.
        assertTrue("4" in nums, nums.toString())
        assertTrue("3.5" in nums, nums.toString())
        assertTrue("2" in nums, nums.toString())
        // 'mitad' maps to 0.5 in PALABRAS_NUM and is included by numeros_de.
        assertTrue("0.5" in nums, nums.toString())
    }

    @Test
    fun `internal claims skip the web entirely`() {
        var searched = false
        val verifier = ClaimVerifier(SearchProvider { _, _ ->
            searched = true
            emptyList()
        })
        val script = script(beat("b1", "En nuestra encuesta interna, el 88% lo logra en 2 semanas"))
        val claim = verifier.claimsOf(script, 6).single()

        val result = verifier.verify(claim)

        assertEquals("INTERNAL", result.state)
        assertEquals(false, searched)
    }

    @Test
    fun `confirmation needs topic tokens and the claim numbers`() {
        val provider = SearchProvider { _, _ ->
            listOf(
                SearchResult(
                    title = "El 92% abandona el habito a los 30 dias estudio",
                    url = "https://example.com/estudio",
                    snippet = "un estudio con 92 por ciento de abandono temprano",
                ),
                SearchResult(
                    title = "Nota de lecheria semanal",
                    url = "https://example.com/leche",
                    snippet = "92 vacas en la semana 30",
                ),
            )
        }
        val verifier = ClaimVerifier(provider)
        val script = script(beat("b1", "El 92% abandona el habito a los 30 dias"))
        val claim = verifier.claimsOf(script, 6).single()

        val result = verifier.verify(claim)

        assertEquals("CONFIRMED", result.state)
        assertEquals(1, result.sources.size)
        assertEquals("https://example.com/estudio", result.sources[0].url)
    }

    @Test
    fun `topic only overlap is doubtful and no overlap is no-source`() {
        val topicOnly = ClaimVerifier(SearchProvider { _, _ ->
            listOf(
                SearchResult(
                    title = "habito dias constancia rutina manana",
                    url = "https://example.com/x",
                    snippet = "habitos diarios y constancia",
                ),
            )
        })
        val script = script(beat("b1", "El 92% abandona el habito a los 30 dias de constancia diaria"))
        val topicClaim = topicOnly.claimsOf(script, 6).single()
        assertEquals("DOUBTFUL", topicOnly.verify(topicClaim).state)

        val none = ClaimVerifier(SearchProvider { _, _ -> emptyList() })
        val claim2 = none.claimsOf(script, 6).single()
        val result2 = none.verify(claim2)
        assertEquals("NO_SOURCE", result2.state)
        assertTrue(result2.sources.isEmpty())
    }

    @Test
    fun `google goto urls lose to real urls among confirmed sources`() {
        val provider = SearchProvider { _, _ ->
            listOf(
                SearchResult(
                    title = "El 92% abandona el habito a los 30 dias estudio completo",
                    url = "https://www.google.com/goto?u=real",
                    snippet = "92 por ciento abandono",
                ),
                SearchResult(
                    title = "El 92% abandona el habito a los 30 dias otra nota",
                    url = "https://example.com/real",
                    snippet = "92 por ciento abandono",
                ),
            )
        }
        val verifier = ClaimVerifier(provider)
        val script = script(beat("b1", "El 92% abandona el habito a los 30 dias"))
        val result = verifier.verify(verifier.claimsOf(script, 6).single())

        assertEquals("CONFIRMED", result.state)
        assertEquals(listOf("https://example.com/real"), result.sources.map { it.url })
    }

    @Test
    fun `max claims caps extraction in beat order`() {
        val script = script(
            beat("b1", "dato 10 primero"),
            beat("b2", "dato 20 segundo"),
            beat("b3", "dato 30 tercero"),
        )
        val claims = ClaimVerifier(SearchProvider { _, _ -> emptyList() }).claimsOf(script, maxClaims = 2)
        assertEquals(listOf("b1", "b2"), claims.map { it.beatId })
    }
}
