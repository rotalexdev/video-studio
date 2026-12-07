package com.rotalex.videostudio.core.engine.script

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.WordEntry
import com.rotalex.videostudio.core.domain.WordList
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class WordFilterTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `bundled list loads 71 terms with legacy severities`() {
        val list = WordListLoader().loadBundled()

        assertEquals(71, list.entries.size)
        assertEquals(42, list.entries.count { it.severity == "blocking" })
        assertEquals(29, list.entries.count { it.severity == "soft" })
        val dineroFacil = list.entries.single { it.term == "dinero facil" }
        assertEquals("estafa_financiera", dineroFacil.category)
        assertEquals("dinero con sistema", dineroFacil.replacement)
        assertEquals(emptyList(), list.whitelistByAccount["riqueza_mental"])
    }

    @Test
    fun `phrase in voice produces a blocking finding`() {
        val filter = WordFilter(WordListLoader().loadBundled())
        val script = script(beats = listOf(beat("segundo", voice = "Esto es dinero facil y rápido.")))

        val findings = filter.scanScript("demo-slug", script)

        assertEquals(1, findings.size)
        val finding = findings.single()
        assertEquals("segundo", finding.beat)
        assertEquals("voice", finding.field)
        assertEquals("blocking", finding.severity)
        assertEquals("estafa_financiera", finding.category)
        assertEquals("dinero facil", finding.term)
        assertEquals("dinero con sistema", finding.replacement)
        assertEquals("demo", finding.account)
    }

    @Test
    fun `repeated term in one field deduplicates but not across fields`() {
        val filter = WordFilter(WordListLoader().loadBundled())
        val sameField = script(
            beats = listOf(beat("segundo", voice = "Dinero facil, dinero facil otra vez.")),
        )
        val bothFields = script(
            beats = listOf(
                beat("segundo", voice = "Esto es dinero facil.", onText = "DINERO FACIL"),
            ),
        )

        assertEquals(1, filter.scanScript("s", sameField).size)
        assertEquals(2, filter.scanScript("s", bothFields).size)
    }

    @Test
    fun `whitelist only suppresses single word terms`() {
        val list = WordList(
            entries = listOf(
                WordEntry(category = "apuestas", severity = "blocking", term = "apostar", replacement = "(reformular)"),
                WordEntry(category = "apuestas", severity = "blocking", term = "apuestas deportivas", replacement = "(fuera de la matriz)"),
            ),
            whitelistByAccount = mapOf("demo" to listOf("apostar", "apuestas deportivas")),
        )
        val script = script(
            beats = listOf(beat("segundo", voice = "No suelo apostar ni seguir apuestas deportivas.")),
        )

        val findings = WordFilter(list).scanScript("s", script)

        assertEquals(listOf("apuestas deportivas"), findings.map { it.term })
    }

    @Test
    fun `topic is scanned with the dash beat`() {
        val filter = WordFilter(WordListLoader().loadBundled())
        val script = script(topic = "El milagro de hoy", beats = listOf(beat("hook", voice = "Todo tranquilo.")))

        val findings = filter.scanScript("s", script)

        assertEquals(1, findings.size)
        assertEquals("-", findings.single().beat)
        assertEquals("topic", findings.single().field)
        assertEquals("milagro", findings.single().term)
        assertEquals("soft", findings.single().severity)
    }

    @Test
    fun `captions under salidas slug publish are scanned`() {
        val salidas = temp.resolve("salidas")
        val publish = salidas.resolve("slugx").resolve("publish")
        Files.createDirectories(publish)
        Files.writeString(publish.resolve("caption-1.txt"), "Dale like y seguí la cuenta.")

        val findings = WordFilter(WordListLoader().loadBundled()).scanCaptions("slugx", "demo", salidas)

        assertEquals(1, findings.size)
        assertEquals("caption-1.txt", findings.single().beat)
        assertEquals("caption", findings.single().field)
        assertEquals("dale like", findings.single().term)
    }

    @Test
    fun `the six official scripts produce no findings`() {
        val loader = WordListLoader()
        val filter = WordFilter(loader.loadBundled())
        val dir = Path.of(assertNotNull(javaClass.getResource("/scripts")).toURI())
        val files = Files.list(dir).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".yaml") }.sorted().toList()
        }
        assertEquals(6, files.size)

        val reader = LegacyScriptReader()
        val findings = files.flatMap { file ->
            filter.scanScript(BibleLintService.slugOf(file.fileName.toString()), reader.read(file))
        }

        assertTrue(findings.isEmpty(), "$findings")
        assertEquals(71, loader.loadBundled().entries.size)
    }

    private fun script(topic: String = "Tema", beats: List<Beat>): Script = Script(
        style = "concept-drop",
        account = "demo",
        duration = 30.0,
        voiceWpm = 155,
        topic = topic,
        beats = beats,
    )

    private fun beat(id: String, voice: String, onText: String = ""): Beat = Beat(
        id = id,
        role = id,
        voice = voice,
        onText = onText,
    )
}
