package com.rotalex.videostudio.core.engine.dub

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DubBuilderTest {

    private val builder = DubBuilder()

    private fun base() = Script(
        style = "myth-tear",
        account = "mentalidad_feroz",
        duration = 30.0,
        topic = "tema base",
        beats = listOf(
            Beat(id = "b1", role = "hook", tIn = 0.0, tOut = 2.0, onText = "titulo corto", voice = "voz base uno"),
            Beat(id = "b2", role = "dato", tIn = 2.0, tOut = 5.0, onText = "dato", voice = "voz base dos", brollCue = "grafico"),
            Beat(id = "cta", role = "cta", tIn = 5.0, tOut = 7.0, onText = "guarda", voice = "cta base"),
        ),
    )

    private fun texts() = DubTexts(
        language = "pt-BR",
        baseScript = "guion-myth-tear_acc-a.yaml",
        topic = "tema traducido",
        beats = mapOf(
            "b1" to DubBeatText(role = null, onText = "titulo", voice = "voz uno"),
            "b2" to DubBeatText(role = "dato-clave", onText = "dado", voice = "voz dos"),
            "cta" to DubBeatText(role = null, onText = "salvar", voice = "cta ok"),
        ),
    )

    @Test
    fun `parseTexts reads language base topic and beats`() {
        val parsed = builder.parseTexts(
            """
            {
              "idioma": "pt-BR",
              "base_guion": "guion-x.yaml",
              "tema": "tema",
              "beats": {
                "b1": {"on_text": "txt", "voz": "voz1"},
                "b2": {"rol": "dato", "on_text": "txt2", "voz": "voz2"}
              }
            }
            """.trimIndent(),
        )
        assertEquals("pt-BR", parsed.language)
        assertEquals("guion-x.yaml", parsed.baseScript)
        assertEquals("tema", parsed.topic)
        assertEquals("voz1", parsed.beats.getValue("b1").voice)
        assertEquals(null, parsed.beats.getValue("b1").role)
        assertEquals("dato", parsed.beats.getValue("b2").role)
    }

    @Test
    fun `parseTexts rejects malformed json and missing fields`() {
        assertFailsWith<DubBuildException> { builder.parseTexts("{roto") }
        val missing = assertFailsWith<DubBuildException> {
            builder.parseTexts("""{"base_guion": "x.yaml", "tema": "t", "beats": {}}""")
        }
        assertTrue(missing.message!!.contains("idioma"), missing.message!!)
        val missingBeatField = assertFailsWith<DubBuildException> {
            builder.parseTexts(
                """{"idioma": "pt-BR", "base_guion": "x.yaml", "tema": "t", "beats": {"b1": {"voz": "v"}}}""",
            )
        }
        assertTrue(missingBeatField.message!!.contains("on_text"), missingBeatField.message!!)
    }

    @Test
    fun `assemble keeps structure timing and declares the dub block`() {
        val (yaml, warnings) = builder.assemble(base(), "abc123sha", texts())

        assertTrue(warnings.isEmpty(), warnings.toString())
        assertTrue(yaml.startsWith("# DUB script"), yaml)
        assertTrue(yaml.contains("estilo: \"myth-tear\""), yaml)
        assertTrue(yaml.contains("cuenta: \"mentalidad_feroz\""), yaml)
        assertTrue(yaml.contains("voz_wpm: 155"), yaml) // base had none -> legacy default
        assertTrue(yaml.contains("tema: \"tema traducido\""), yaml)
        assertTrue(yaml.contains("voz: \"voz uno\""), yaml)
        assertTrue(yaml.contains("rol: \"dato-clave\""), yaml) // translated role wins
        assertTrue(yaml.contains("rol: \"hook\""), yaml) // null translated role keeps base
        assertTrue(yaml.contains("broll_cue: \"grafico\""), yaml)
        assertTrue(yaml.contains("idioma: \"pt-BR\""), yaml)
        assertTrue(yaml.contains("base_guion: \"guion-myth-tear_acc-a.yaml\""), yaml)
        assertTrue(yaml.contains("base_sha256: \"abc123sha\""), yaml)
        assertTrue(yaml.contains("pendiente_voz: true"), yaml)
    }

    @Test
    fun `assemble rejects missing and extra beats`() {
        val missingTexts = texts().copy(beats = texts().beats - "cta")
        val missing = assertFailsWith<DubBuildException> {
            builder.assemble(base(), "sha", missingTexts)
        }
        assertTrue(missing.message!!.contains("cta"), missing.message!!)

        val extraTexts = texts().copy(
            beats = texts().beats + ("sobrante" to DubBeatText(onText = "x", voice = "y")),
        )
        val extra = assertFailsWith<DubBuildException> {
            builder.assemble(base(), "sha", extraTexts)
        }
        assertTrue(extra.message!!.contains("sobrante"), extra.message!!)
    }

    @Test
    fun `overflow warnings fire above the legacy thresholds`() {
        val longTexts = texts().copy(
            beats = texts().beats.mapValues { (id, beat) ->
                when (id) {
                    "b1" -> beat.copy(onText = "un titulo traducido notablemente mas largo que el original")
                    "b2" -> beat.copy(voice = "voz traducida dos mucho mucho mas larga que la base original")
                    else -> beat
                }
            },
        )

        val (_, warnings) = builder.assemble(base(), "sha", longTexts)

        assertEquals(2, warnings.size, warnings.toString())
        assertTrue(warnings[0].contains("b1: on_text"), warnings[0])
        assertTrue(warnings[0].contains("review the card"), warnings[0])
        assertTrue(warnings[1].contains("b2: voice"), warnings[1])
        assertTrue(warnings[1].contains("overflow the window"), warnings[1])
    }

    @Test
    fun `output file name follows the legacy pattern`() {
        assertEquals(
            "guion-myth-tear_acc-a-dubptbr.yaml",
            builder.outputFileName("guion-myth-tear_acc-a.yaml", "pt-BR"),
        )
        assertEquals(
            "guion-x-dubes419.yaml",
            builder.outputFileName("guion-x.yaml", "es-419"),
        )
    }
}
