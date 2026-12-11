package com.rotalex.videostudio.core.engine.playbook

import com.rotalex.videostudio.core.engine.series.SeriesEpisodeInput
import com.rotalex.videostudio.core.engine.series.SeriesInput
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class PlaybookGeneratorTest {

    @TempDir
    lateinit var root: Path

    private val generator = PlaybookGenerator()

    private fun seriesFile() = SeriesInput(
        file = "acc-a.yml",
        account = "acc-a",
        name = "Rutina diaria",
        episodes = listOf(
            SeriesEpisodeInput(n = 1, topic = "tema uno", slug = "uno-acc-a"),
            SeriesEpisodeInput(n = 2, topic = "tema dos"),
            SeriesEpisodeInput(n = 3, topic = "tema tres"),
        ),
    )

    @Test
    fun `next episode is the first scriptless episode of the account series file`() {
        val (name, text) = generator.nextEpisode(listOf(seriesFile()), "acc-a")
        assertEquals("Rutina diaria", name)
        assertEquals("EP2: tema dos", text)

        val done = seriesFile().copy(
            episodes = listOf(
                SeriesEpisodeInput(n = 1, topic = "tema uno", slug = "uno-acc-a"),
                SeriesEpisodeInput(n = 2, topic = "tema dos", slug = "dos-acc-a"),
            ),
        )
        assertEquals("EP2", generator.nextEpisode(listOf(done), "acc-a").second)

        val (missingName, missingText) = generator.nextEpisode(listOf(seriesFile()), "ghost")
        assertEquals("(series to define)", missingName)
        assertEquals("next episode (to define)", missingText)

        val empty = SeriesInput(file = "acc-a.yml", account = "acc-a", name = "Vacia")
        assertEquals("next episode (to define)", generator.nextEpisode(listOf(empty), "acc-a").second)
    }

    @Test
    fun `generate renders the full sheet with templates and undefined fallback`() {
        val text = generator.generate(
            account = PlaybookAccountInput(id = "acc-a", personality = "directo"),
            tone = "seco",
            treatment = "voseo",
            seriesName = "Rutina diaria",
            nextEpisodeText = "EP2: tema dos",
            templatesText = mapOf(
                "pregunta" to "Respuesta corta aqui.",
                "elogio" to "Gracias, ahora aplica una cosa.",
            ),
        )

        assertTrue(text.contains("# Comment playbook -- acc-a (T24)"), text)
        assertTrue(text.contains("Personality: directo"), text)
        assertTrue(text.contains("Treatment: voseo"), text)
        assertTrue(text.contains("Bible tone: seco"), text)
        assertTrue(text.contains("Rutina diaria"), text)
        assertTrue(text.contains("EP2: tema dos"), text)
        assertTrue(text.contains("- **pregunta**: Respuesta corta aqui."), text)
        assertTrue(text.contains("- **elogio**: Gracias, ahora aplica una cosa."), text)
        assertTrue(text.contains("- **critica**: (template not defined)"), text)
        assertTrue(text.contains("## Golden rules"), text)
        assertTrue(text.contains("metricas.csv"), text)
        assertEquals(6, PlaybookGenerator.TYPES.count { type -> "**$type**" in text })
    }

    @Test
    fun `bundled templates carry the three legacy voices with six types each`() {
        val templates = generator.loadTemplates(root)

        assertEquals(
            setOf("mentalidad_feroz", "estoico_diario", "riqueza_mental"),
            templates.keys,
        )
        for ((account, bodies) in templates) {
            assertEquals(
                PlaybookGenerator.TYPES.toSet(),
                bodies.keys,
                account,
            )
            assertTrue(bodies.values.all { it.isNotBlank() }, account)
        }
        assertTrue(
            templates.getValue("estoico_diario").getValue("pregunta").contains("{respuesta_corta}"),
        )
    }

    @Test
    fun `payload templates override the bundled catalogue`() {
        val dir = generator.playbooksDir(root)
        Files.createDirectories(dir)
        Files.writeString(
            dir.resolve("templates.yml"),
            """
            acc-a:
              pregunta: "Mi respuesta?"
              critica: "Mi critica."
              elogio: "Mi elogio."
              pedido_mas: "Mi pedido."
              dato_dudoso: "Mi dato."
              troll_spam: "Mi troll."
            """.trimIndent(),
        )

        val templates = generator.loadTemplates(root)
        assertEquals(setOf("acc-a"), templates.keys)
        assertEquals("Mi respuesta?", templates.getValue("acc-a").getValue("pregunta"))
    }

    @Test
    fun `tone prefers the legacy bible and falls back to personality`() {
        val biblias = root.resolve("fabrica-guiones/biblias")
        Files.createDirectories(biblias)
        Files.writeString(
            biblias.resolve("acc-a.yml"),
            """
            tono: seco
            tratamiento: vos
            """.trimIndent(),
        )

        val withBible = generator.toneOf(root, PlaybookAccountInput(id = "acc-a", personality = "directo"))
        assertEquals("seco" to "vos", withBible)

        val withoutBible = generator.toneOf(
            root,
            PlaybookAccountInput(id = "acc-b", personality = "calmo"),
        )
        assertEquals("calmo" to "voseo", withoutBible)
    }

    @Test
    fun `gate reports missing sheets and incomplete templates`() {
        val dir = generator.playbooksDir(root)
        Files.createDirectories(dir)
        Files.writeString(
            dir.resolve("acc-a.md"),
            "# Playbook\n- **pregunta**: x\n- **critica**: y\n",
        )
        Files.writeString(dir.resolve("acc-b.md"), "   \n")

        val findings = generator.gate(
            accounts = listOf(
                PlaybookAccountInput(id = "acc-a"),
                PlaybookAccountInput(id = "acc-b"),
                PlaybookAccountInput(id = "acc-c"),
            ),
            playbooksDir = dir,
        )

        assertEquals(
            listOf("P2-plantillas", "P1-sin-playbook", "P1-sin-playbook"),
            findings.map { it.rule },
        )
        assertTrue(findings[0].detail.contains("acc-a: 2/6"), findings[0].detail)
        assertTrue(findings[1].detail.contains("acc-b"), findings[1].detail)
    }

    @Test
    fun `gate passes complete written sheets`() {
        val dir = generator.playbooksDir(root)
        Files.createDirectories(dir)
        val sheet = generator.generate(
            account = PlaybookAccountInput(id = "acc-a"),
            tone = "",
            treatment = "voseo",
            seriesName = "S",
            nextEpisodeText = "EP1",
            templatesText = PlaybookGenerator.TYPES.associateWith { "texto $it" },
        )
        Files.writeString(dir.resolve("acc-a.md"), sheet)

        val findings = generator.gate(
            listOf(PlaybookAccountInput(id = "acc-a")),
            dir,
        )
        assertTrue(findings.isEmpty(), findings.toString())
    }
}
