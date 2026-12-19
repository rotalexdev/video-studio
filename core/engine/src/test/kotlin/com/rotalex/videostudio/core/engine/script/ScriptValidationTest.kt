package com.rotalex.videostudio.core.engine.script

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.ScriptValidation
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScriptValidationTest {
    private val validator = ScriptValidator()

    @Test
    fun `valid script passes every check`() {
        val result = validator.validate(validScript())

        assertTrue(result.ok)
        assertEquals(10, result.checks.size)
        assertTrue(result.checks.all { it.ok })
        assertNull(result.checks.firstOrNull { it.id == "cta" })
    }

    @Test
    fun `unknown style fails with the single estilo check`() {
        val result = validator.validate(validScript().copy(style = "nope"))

        assertFalse(result.ok)
        assertEquals(listOf("estilo"), result.checks.map { it.id })
        assertFalse(result.checks.single().ok)
    }

    @Test
    fun `gap between beats fails cobertura`() {
        val script =
            validScript().copy(
                beats =
                    validScript().beats.mapIndexed { index, beat ->
                        if (index == 1) beat.copy(tIn = 3.5) else beat
                    },
            )

        val result = validator.validate(script)

        assertFalse(result.check("cobertura").ok)
        assertTrue(result.check("cobertura").detail.contains("porque"))
    }

    @Test
    fun `hook longer than three seconds fails hook-ventana`() {
        val beats =
            validScript().beats.mapIndexed { index, beat ->
                when (index) {
                    0 -> beat.copy(tOut = 4.0)
                    1 -> beat.copy(tIn = 4.0)
                    else -> beat
                }
            }

        val result = validator.validate(validScript().copy(beats = beats))

        assertFalse(result.check("hook-ventana").ok)
    }

    @Test
    fun `hook first sentence over twelve words fails hook-punch`() {
        val script =
            withBeat(0) {
                it.copy(voice = "Carga cognitiva es todo lo que tu cabeza procesa cada día sin parar.")
            }

        val result = validator.validate(script)

        assertFalse(result.check("hook-punch").ok)
    }

    @Test
    fun `duration outside the style range fails duracion`() {
        val result = validator.validate(validScript().copy(duration = 41.0))

        assertFalse(result.check("duracion").ok)
    }

    @Test
    fun `required cta missing in the last beat fails cta`() {
        val beats =
            validScript().beats.mapIndexed { index, beat ->
                when (index) {
                    2 -> beat.copy(brollCue = "archive")
                    4 -> beat.copy(voice = "Una oración para cerrar el concepto de hoy con calma.")
                    else -> beat
                }
            }
        val script = validScript().copy(style = "myth-tear", beats = beats)

        val result = validator.validate(script)

        assertFalse(result.check("cta").ok)
    }

    @Test
    fun `beat without on_screen fails on-screen`() {
        val script = withBeat(1) { it.copy(onScreen = null) }

        val result = validator.validate(script)

        assertFalse(result.check("on-screen").ok)
        assertTrue(result.check("on-screen").detail.contains("porque"))
    }

    @Test
    fun `voice over the density band fails voz-densa`() {
        val script =
            withBeat(1) {
                it.copy(
                    voice =
                        "La industria vende capacidad sin parar un segundo cada día. " +
                            "Pero tu problema casi nunca es capacidad: es carga diaria y constante. " +
                            "La salida no es sumar más hábitos ni más sistemas nuevos hoy.",
                )
            }

        val result = validator.validate(script)

        assertFalse(result.check("voz-densa").ok)
    }

    @Test
    fun `voice under the density band fails voz-muerta`() {
        val script = withBeat(1) { it.copy(voice = "Muy poco.") }

        val result = validator.validate(script)

        assertFalse(result.check("voz-muerta").ok)
    }

    @Test
    fun `sentence over sixteen words fails oraciones`() {
        val script =
            withBeat(2) {
                it.copy(
                    voice =
                        "Antes de sumar un hábito nuevo restale una decisión importante " +
                            "a tu mañana y fijá una hora para sentarse.",
                )
            }

        val result = validator.validate(script)

        assertFalse(result.check("oraciones").ok)
    }

    @Test
    fun `all caps voice fails higiene`() {
        val script = withBeat(1) { it.copy(voice = it.voice.uppercase()) }

        val result = validator.validate(script)

        assertFalse(result.check("higiene").ok)
    }

    @Test
    fun `emoji in voice fails higiene`() {
        val script = withBeat(1) { it.copy(voice = "🔥 ${it.voice}") }

        val result = validator.validate(script)

        assertFalse(result.check("higiene").ok)
    }

    @Test
    fun `required broll not declared fails broll`() {
        val script = withBeat(0) { it.copy(brollCue = null) }

        val result = validator.validate(script)

        assertFalse(result.check("broll").ok)
        assertTrue(result.check("broll").detail.contains("definicion"))
    }

    @Test
    fun `reader maps the legacy yaml shape`() {
        val script =
            LegacyScriptReader().readText(
                """
                estilo: concept-drop
                cuenta: riqueza_mental
                duracion: 30
                voz_wpm: 155
                tema: Atención
                beats:
                  - id: definicion
                    rol: Definición
                    t_in: 0
                    t_out: 2.5
                    on_screen: narrative/definition-card
                    on_text: ATENCIÓN
                    voz: "La atención hoy."
                    broll_cue: archivo
                """.trimIndent(),
            )

        assertEquals("concept-drop", script.style)
        assertEquals("riqueza_mental", script.account)
        assertEquals(30.0, script.duration)
        assertEquals(155, script.voiceWpm)
        assertEquals("Atención", script.topic)
        val beat = script.beats.single()
        assertEquals("definicion", beat.id)
        assertEquals("Definición", beat.role)
        assertEquals(2.5, beat.tOut)
        assertEquals("narrative/definition-card", beat.onScreen)
        assertEquals("La atención hoy.", beat.voice)
        assertEquals("archivo", beat.brollCue)
    }

    @Test
    fun `the six official scripts match the legacy outcome`() {
        val dir = Path.of(assertNotNull(javaClass.getResource("/scripts")).toURI())
        val files =
            Files.list(dir).use { stream ->
                stream.filter { it.fileName.toString().endsWith(".yaml") }.sorted().toList()
            }
        assertEquals(6, files.size)

        val reader = LegacyScriptReader()
        val styles = mutableSetOf<String>()
        for (file in files) {
            val script = reader.read(file)
            styles += script.style
            val result = validator.validate(script)
            assertTrue(result.ok, "${file.fileName}: ${result.checks.filter { !it.ok }}")
        }
        assertEquals(
            setOf("concept-drop", "method-steps", "myth-tear", "objection-chat", "stat-rush", "story-turn"),
            styles,
        )
    }

    private fun ScriptValidation.check(id: String) =
        assertNotNull(
            checks.firstOrNull { it.id == id },
            "missing check $id",
        )

    private fun withBeat(
        index: Int,
        transform: (Beat) -> Beat,
    ): Script {
        val base = validScript()
        return base.copy(beats = base.beats.mapIndexed { i, beat -> if (i == index) transform(beat) else beat })
    }

    private fun validScript(): Script =
        Script(
            style = "concept-drop",
            account = "riqueza_mental",
            duration = 30.0,
            voiceWpm = 155,
            topic = "Atención",
            beats =
                listOf(
                    beat(
                        id = "definicion",
                        tIn = 0.0,
                        tOut = 3.0,
                        voice = "Carga cognitiva: lo que procesa tu cabeza hoy.",
                        onScreen = "narrative/definition-card",
                        brollCue = "archive",
                    ),
                    beat(
                        id = "porque",
                        tIn = 3.0,
                        tOut = 12.0,
                        voice =
                            "La industria vende capacidad sin parar un segundo. " +
                                "Pero tu problema casi nunca es capacidad: es carga diaria.",
                        onScreen = "text/keyword-pop",
                    ),
                    beat(
                        id = "aplicacion",
                        tIn = 12.0,
                        tOut = 20.0,
                        voice =
                            "Antes de sumar un hábito, restale una decisión. " +
                                "Elegí hoy a qué hora te sentás mañana temprano.",
                        onScreen = "text/typewriter",
                    ),
                    beat(
                        id = "eco",
                        tIn = 20.0,
                        tOut = 25.0,
                        voice =
                            "No necesitás más disciplina para sostener un cambio. " +
                                "Necesitás menos carga mental cada día.",
                        onScreen = "text/quote-card",
                    ),
                    beat(
                        id = "cta",
                        tIn = 25.0,
                        tOut = 30.0,
                        voice = "Si esto te sirvió, seguí la cuenta: un concepto por día.",
                        onScreen = "host/follow-cta",
                    ),
                ),
        )

    private fun beat(
        id: String,
        tIn: Double,
        tOut: Double,
        voice: String,
        onScreen: String?,
        brollCue: String? = null,
    ): Beat =
        Beat(
            id = id,
            role = id,
            tIn = tIn,
            tOut = tOut,
            onScreen = onScreen,
            onText = "",
            voice = voice,
            brollCue = brollCue,
        )

    @Test
    fun `legacy reader maps canonical card params and continuity key`() {
        val yaml =
            """
            estilo: concept-drop
            cuenta: riqueza_mental
            duracion: 4.0
            tema: typed
            beats:
              - id: progreso
                rol: Definicion
                t_in: 0.0
                t_out: 4.0
                on_screen: data/progress-ring
                on_text: "92% del sueldo"
                voz: texto
                card_params:
                  percent: {type: int, value: 68}
                  label: {type: text, value: "del sueldo registrado"}
                continuity_key: run
            """.trimIndent()

        val parsedBeat = LegacyScriptReader().readText(yaml).beats.single()

        assertEquals(
            com.rotalex.videostudio.core
                .domain
                .CardParamValue
                .IntValue(68),
            parsedBeat.cardParams["percent"],
        )
        assertEquals(
            com.rotalex.videostudio.core
                .domain
                .CardParamValue
                .Text("del sueldo registrado"),
            parsedBeat.cardParams["label"],
        )
        assertEquals("run", parsedBeat.continuityKey)
    }
}
