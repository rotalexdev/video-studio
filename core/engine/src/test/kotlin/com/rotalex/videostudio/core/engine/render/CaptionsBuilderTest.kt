package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class CaptionsBuilderTest {
    private val builder = CaptionsBuilder()

    private fun script(): Script = Script(
        style = "stat-rush",
        account = "mentalidad_feroz",
        duration = 4.0,
        voiceWpm = 155,
        topic = "Datos",
        beats = listOf(
            Beat(
                id = "definicion",
                role = "Definición",
                tIn = 0.0,
                tOut = 2.5,
                onScreen = "narrative/definition-card",
                onText = "EL 92",
                voice = "El noventa y dos por ciento abandona antes temprano",
            ),
            Beat(
                id = "porque",
                role = "Por qué",
                tIn = 2.5,
                tOut = 4.0,
                onScreen = "text/keyword-pop",
                onText = "SOLO TRES",
                voice = "Solo tres de diez",
            ),
        ),
    )

    @Test
    fun `beat cues keep planned windows and original voice text`() {
        val cues = builder.beatCues(script())

        assertEquals(2, cues.size)
        assertEquals("definicion", cues[0].beatId)
        assertEquals(0.0, cues[0].startS)
        assertEquals(2.5, cues[0].endS)
        assertEquals("El noventa y dos por ciento abandona antes temprano", cues[0].text)
        assertEquals(2.5, cues[1].startS)
        assertEquals(4.0, cues[1].endS)
    }

    @Test
    fun `word cues group three uppercase words per line`() {
        val cues = builder.wordCues(script())

        assertEquals(5, cues.size)
        assertEquals("EL NOVENTA Y", cues[0].text)
        assertEquals(0.0, cues[0].startS)
        assertEquals(0.8333, cues[0].endS, 0.001)
        assertEquals("DOS POR CIENTO", cues[1].text)
        assertEquals("ABANDONA ANTES TEMPRANO", cues[2].text)
        assertEquals(2.5, cues[2].endS, 0.001)
        assertEquals("SOLO TRES DE", cues[3].text)
        assertEquals(2.5, cues[3].startS)
        assertEquals(3.625, cues[3].endS, 0.001)
        assertEquals("DIEZ", cues[4].text)
        assertEquals(4.0, cues[4].endS)
    }

    @Test
    fun `srt beat cues wrap at 42 columns`() {
        val srt = builder.formatSrt(builder.beatCues(script()))

        val expected = """
            1
            00:00:00,000 --> 00:00:02,500
            El noventa y dos por ciento abandona antes
            temprano

            2
            00:00:02,500 --> 00:00:04,000
            Solo tres de diez
        """.trimIndent() + "\n"
        assertEquals(expected, srt)
    }

    @Test
    fun `vtt carries the webvtt header and dot timestamps`() {
        val vtt = builder.formatVtt(builder.beatCues(script()))

        assertTrue(vtt.startsWith("WEBVTT\n\n00:00:00.000 --> 00:00:02.500\n"), vtt)
        assertTrue(vtt.contains("00:00:02.500 --> 00:00:04.000\nSolo tres de diez"), vtt)
    }

    @Test
    fun `ass dialogues carry per-word karaoke fills`() {
        val ass = builder.formatAss(builder.wordCues(script()))

        assertTrue(ass.contains("PlayResX: 1080"), ass)
        assertTrue(ass.contains("Style: CK,Anton,80,&H00ACB4FF"), ass)
        val firstDialogue = ass.lineSequence().first { it.startsWith("Dialogue:") }
        assertEquals(
            "Dialogue: 0,0:00:00.00,0:00:00.83,CK,,0,0,0,,{\\kf28}EL {\\kf28}NOVENTA {\\kf28}Y",
            firstDialogue,
        )
    }

    @Test
    fun `timestamps format hours minutes and millis`() {
        val srt = builder.formatSrt(
            listOf(
                com.rotalex.videostudio.core.domain.CaptionCue(
                    beatId = "b",
                    startS = 3660.0,
                    endS = 3661.234,
                    text = "Hola",
                ),
            ),
        )

        assertEquals("1\n01:01:00,000 --> 01:01:01,234\nHola\n", srt)
    }

    @Test
    fun `empty script yields no cues`() {
        val empty = Script(style = "concept-drop")

        assertTrue(builder.beatCues(empty).isEmpty())
        assertTrue(builder.wordCues(empty).isEmpty())
        assertEquals("", builder.formatSrt(emptyList()))
        assertEquals("WEBVTT\n", builder.formatVtt(emptyList()))
    }
}
