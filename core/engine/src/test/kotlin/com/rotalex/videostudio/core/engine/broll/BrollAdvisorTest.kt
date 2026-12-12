package com.rotalex.videostudio.core.engine.broll

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class BrollAdvisorTest {

    @TempDir
    lateinit var root: Path

    private val advisor = BrollAdvisor()

    private fun bank() = BrollBank(
        byRole = mapOf(
            "definicion" to BrollRule(
                searchTerms = listOf("definicion termino", "libro abierto", "extra no usado"),
                note = "Nota rol.",
            ),
            "dato" to BrollRule(searchTerms = listOf("datos pantalla"), note = "Nota dato."),
        ),
        byStyle = mapOf(
            "story-turn" to BrollRule(contextTerms = listOf("contexto estilo"), note = "Nota estilo."),
        ),
        byAccount = mapOf(
            "acc-a" to BrollRule(note = "Nota cuenta.", avoid = listOf("evitar esto")),
        ),
        generic = listOf("b-roll generico", "stock video"),
    )

    private fun beat(
        id: String,
        role: String,
        cue: String? = null,
        tIn: Double = 0.0,
        tOut: Double = 3.0,
    ) = Beat(id = id, role = role, tIn = tIn, tOut = tOut, voice = "voz", brollCue = cue)

    @Test
    fun `cue defined treats placeholders as undefined`() {
        assertTrue(advisor.cueDefined(beat("b1", "dato", cue = "playa al atardecer")))
        assertEquals(false, advisor.cueDefined(beat("b1", "dato", cue = null)))
        assertEquals(false, advisor.cueDefined(beat("b1", "dato", cue = "a definir")))
        assertEquals(false, advisor.cueDefined(beat("b1", "dato", cue = "  TBD ")))
        assertEquals(false, advisor.cueDefined(beat("b1", "dato", cue = "A-Definir")))
    }

    @Test
    fun `suggestion layers role then style context then generic`() {
        val suggestion = advisor.suggestionFor(
            beat = beat("b1", "Definición"),
            style = "story-turn",
            account = "acc-a",
            bank = bank(),
        )

        assertEquals("role:definicion", suggestion.origin)
        // First two role terms plus the style context term.
        assertEquals(
            listOf("definicion termino", "libro abierto", "contexto estilo"),
            suggestion.searchTerms,
        )
        assertEquals("Nota rol. Nota estilo. Nota cuenta.", suggestion.note)
        assertEquals(listOf("evitar esto"), suggestion.avoid)

        val generic = advisor.suggestionFor(
            beat = beat("b2", "cierre-emotivo"),
            style = "otro-estilo",
            account = "acc-z",
            bank = bank(),
        )
        assertEquals("generic", generic.origin)
        assertEquals(listOf("b-roll generico", "stock video"), generic.searchTerms)
        assertEquals("", generic.note)
    }

    @Test
    fun `empty role terms fall back to the full generic list but keep origin`() {
        val bank = bank().copy(
            byRole = mapOf("dato" to BrollRule(searchTerms = emptyList(), note = "sin terminos")),
        )
        val suggestion = advisor.suggestionFor(
            beat = beat("b1", "dato-extra"),
            style = "sin-estilo",
            account = "acc-z",
            bank = bank,
        )
        assertEquals("role:dato", suggestion.origin)
        assertEquals(listOf("b-roll generico", "stock video"), suggestion.searchTerms)
    }

    @Test
    fun `duration prefers manifest measure then plan window`() {
        val measured = advisor.durationOf(
            beat("b1", "dato", tIn = 0.0, tOut = 9.0),
            mapOf("b1" to 2.26),
        )
        assertEquals(2.3, measured)

        val planned = advisor.durationOf(beat("b1", "dato", tIn = 1.0, tOut = 4.5), emptyMap())
        assertEquals(3.5, planned)

        val unplanned = advisor.durationOf(beat("b1", "dato", tIn = 0.0, tOut = 0.0), emptyMap())
        assertEquals(null, unplanned)
    }

    private fun sampleScript(): BrollScriptInput = BrollScriptInput(
        slug = "uno-acc-a",
        fileName = "guion-uno_acc-a.yaml",
        script = Script(
            style = "story-turn",
            account = "acc-a",
            topic = "tema",
            beats = listOf(
                beat("b1", "Definición", cue = null, tIn = 0.0, tOut = 3.0),
                beat("b2", "dato", cue = "grafico de barras", tIn = 3.0, tOut = 5.0),
                beat("b3", "dato", cue = "a definir", tIn = 5.0, tOut = 8.0),
            ),
        ),
    )

    @Test
    fun `analyze computes coverage pending suggestions and durations`() {
        val report = advisor.analyze(
            scripts = listOf(sampleScript()),
            bank = bank(),
            manifestDurationsByFile = mapOf("guion-uno_acc-a.yaml" to mapOf("b3" to 2.26)),
        )

        assertEquals(3, report.totalBeats)
        assertEquals(1, report.defined)
        assertEquals(33.3, report.coveragePct)
        assertEquals(2, report.pending.size)

        val first = report.pending[0]
        assertEquals("b1", first.beat)
        assertEquals(3.0, first.durationS)
        assertEquals("role:definicion", first.suggestion?.origin)

        val third = report.pending[1]
        assertEquals("b3", third.beat)
        assertEquals(2.3, third.durationS)
        assertEquals("a definir", third.currentCue)
    }

    @Test
    fun `shopping list groups identical searches by total seconds`() {
        val report = advisor.analyze(
            scripts = listOf(sampleScript()),
            bank = bank(),
            manifestDurationsByFile = mapOf("guion-uno_acc-a.yaml" to mapOf("b3" to 1.0)),
        )

        // b1 (definicion+contexto, 3.0s) and b3 (dato beats style context
        // term appended after its own first term) form separate groups.
        assertEquals(2, report.shoppingList.size)
        val first = report.shoppingList[0]
        assertEquals(3.0, first.totalSeconds)
        assertEquals(listOf("uno-acc-a·b1 (3.0s)"), first.beats)
        assertTrue(first.searchTerms.contains("definicion termino"), first.searchTerms)
    }

    @Test
    fun `analyze is deterministic across runs`() {
        val first = advisor.analyze(listOf(sampleScript()), bank(), emptyMap())
        val second = advisor.analyze(listOf(sampleScript()), bank(), emptyMap())
        assertEquals(first, second)
    }

    @Test
    fun `empty corpus reports full coverage`() {
        val report = advisor.analyze(emptyList(), bank(), emptyMap())
        assertEquals(0, report.totalBeats)
        assertEquals(100.0, report.coveragePct)
        assertTrue(report.pending.isEmpty())
        assertTrue(report.shoppingList.isEmpty())
    }

    @Test
    fun `bank parses the legacy yaml shape in file order`() {
        val text = """
            por_rol:
              definicion:
                buscar: ["definicion termino", "libro abierto"]
                nota: "Nota rol."
              dato:
                buscar: ["datos pantalla"]
            por_estilo:
              story-turn:
                buscar_contexto: ["contexto estilo"]
                nota: "Nota estilo."
            por_cuenta:
              acc-a:
                nota: "Nota cuenta."
                evitar: ["evitar esto"]
            generico:
              buscar: ["b-roll generico", "stock video"]
        """.trimIndent()

        val bank = advisor.loadBankText(text)

        assertEquals(listOf("definicion", "dato"), bank.byRole.keys.toList())
        assertEquals(listOf("definicion termino", "libro abierto"), bank.byRole.getValue("definicion").searchTerms)
        assertEquals(listOf("contexto estilo"), bank.byStyle.getValue("story-turn").contextTerms)
        assertEquals(listOf("evitar esto"), bank.byAccount.getValue("acc-a").avoid)
        assertEquals(listOf("b-roll generico", "stock video"), bank.generic)
    }

    @Test
    fun `manifest durations index by script file and beat id`() {
        val pkg = root.resolve("fabrica-guiones/salidas/pkg-a")
        Files.createDirectories(pkg)
        Files.writeString(
            pkg.resolve("manifest.json"),
            """{"guion": {"file": "guion-uno_acc-a.yaml"}, "audio": {"per_beat": {"b1": {"duracion_s": 2.26}, "b2": {"duracion_s": 1.0}}}}""",
        )
        val broken = root.resolve("fabrica-guiones/salidas/pkg-roto")
        Files.createDirectories(broken)
        Files.writeString(broken.resolve("manifest.json"), "roto")

        val durations = advisor.manifestDurations(root)

        assertEquals(mapOf("b1" to 2.26, "b2" to 1.0), durations["guion-uno_acc-a.yaml"])
        assertEquals(1, durations.size)
    }

    @Test
    fun `readBank fails with a clear error when the bank is missing`() {
        val error = runCatching { advisor.readBank(root.resolve("nada")) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException, error.toString())
        assertTrue(error!!.message!!.contains("B-roll bank not found"), error.message)
    }
}
