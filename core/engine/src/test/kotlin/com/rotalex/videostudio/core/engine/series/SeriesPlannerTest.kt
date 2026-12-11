package com.rotalex.videostudio.core.engine.series

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class SeriesPlannerTest {

    @TempDir
    lateinit var root: Path

    private fun shaOf(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun fabrica(): Path {
        val dir = root.resolve("fabrica-guiones")
        Files.createDirectories(dir.resolve("guiones"))
        Files.createDirectories(dir.resolve("salidas"))
        return dir
    }

    private fun writeScript(name: String, text: String): String {
        Files.writeString(fabrica().resolve("guiones").resolve(name), text)
        return shaOf(text)
    }

    private fun writeManifest(folder: String, sha: String) {
        val pkg = fabrica().resolve("salidas").resolve(folder)
        Files.createDirectories(pkg)
        Files.writeString(
            pkg.resolve("manifest.json"),
            """{"guion": {"sha256": "$sha"}}""",
        )
    }

    private fun seriesA() = SeriesInput(
        file = "rutina.yml",
        account = "acc-a",
        name = "Rutina diaria",
        premise = "Un habito por episodio",
        episodes = listOf(
            SeriesEpisodeInput(n = 1, topic = "tema uno", slug = "uno-acc-a", published = true),
            SeriesEpisodeInput(n = 2, topic = "tema dos", slug = "dos-acc-a"),
            SeriesEpisodeInput(n = 3, topic = "alpha beta gamma delta"),
            SeriesEpisodeInput(n = 4, topic = "tema cuatro", slug = "cuatro-acc-a"),
        ),
    )

    @Test
    fun `episode states derive from package freshness and the published flag`() {
        val shaUno = writeScript("guion-uno_acc-a.yaml", "uno")
        val shaDos = writeScript("guion-dos_acc-a.yaml", "dos")
        writeManifest("pkg-uno", shaUno)

        val report = SeriesPlanner().build(
            payloadRoot = root,
            series = listOf(seriesA()),
            scripts = listOf(
                SeriesScriptInput(slug = "uno-acc-a", topic = "tema uno", sha256 = shaUno),
                SeriesScriptInput(slug = "dos-acc-a", topic = "tema dos", sha256 = shaDos),
            ),
        )

        val entry = report.series.single()
        assertEquals(
            listOf("published", "script", "brief", "script"),
            entry.episodes.map { it.state },
        )
        assertEquals(3, entry.nextEpisode)
        // cuatro-acc-a is referenced but has no script file: G3 only.
        assertEquals(listOf("G3-guion-existe"), report.findings.map { it.rule })
    }

    @Test
    fun `published without package and broken numbering fail G2 and G1`() {
        val shaUno = writeScript("guion-uno_acc-a.yaml", "uno")
        val series = SeriesInput(
            file = "serie-x.yml",
            account = "acc-a",
            name = "X",
            episodes = listOf(
                SeriesEpisodeInput(n = 2, topic = "tema uno", slug = "uno-acc-a", published = true),
                SeriesEpisodeInput(n = 4, topic = "tema dos"),
            ),
        )

        val report = SeriesPlanner().build(
            payloadRoot = root,
            series = listOf(series),
            scripts = listOf(SeriesScriptInput(slug = "uno-acc-a", topic = "tema uno", sha256 = shaUno)),
        )

        assertEquals(listOf("G1-numeracion", "G2-paquete-vigente"), report.findings.map { it.rule })
        assertEquals("published-no-package", report.series.single().episodes[0].state)
        assertEquals(4, report.series.single().nextEpisode)
    }

    @Test
    fun `empty series fails G5`() {
        val report = SeriesPlanner().build(
            payloadRoot = root,
            series = listOf(SeriesInput(file = "vacia.yml", account = "acc-a", name = "Vacia")),
            scripts = emptyList(),
        )

        assertEquals(listOf("G5-serie-con-eps"), report.findings.map { it.rule })
        assertTrue(report.findings.single().detail.contains("vacia.yml"))
    }

    @Test
    fun `brief topic collision warns G4 at the legacy threshold`() {
        val sha = writeScript("guion-x_acc-a.yaml", "x")
        writeManifest("pkg-x", sha)
        // dos-acc-a has a current package; its topic shares 3 of the 4
        // content tokens of the EP3 brief topic (0.75 >= 0.55).
        val scriptSha = shaOf("dos")
        writeManifest("pkg-dos", scriptSha)

        val report = SeriesPlanner().build(
            payloadRoot = root,
            series = listOf(seriesA()),
            scripts = listOf(
                SeriesScriptInput(slug = "uno-acc-a", topic = "tema uno", sha256 = shaOf("uno")),
                SeriesScriptInput(slug = "dos-acc-a", topic = "alpha beta gamma extra", sha256 = scriptSha),
            ),
        )

        val g4 = report.findings.filter { it.rule == "G4-colision-tema" }
        assertEquals(1, g4.size, report.findings.toString())
        assertEquals("AVISO", g4.single().severity)
        assertTrue(g4.single().detail.contains("overlap 0.75"), g4.single().detail)
        assertTrue(g4.single().detail.contains("EP3"), g4.single().detail)
    }

    @Test
    fun `overlap coefficient is asymmetric and zero on empty tokens`() {
        assertEquals(0.75, SeriesPlanner.overlapCoefficient("alpha beta gamma delta", "alpha beta gamma extra"))
        assertEquals(1.0, SeriesPlanner.overlapCoefficient("alpha beta", "alpha beta gamma delta"))
        assertEquals(0.5, SeriesPlanner.overlapCoefficient("alpha beta gamma delta", "alpha beta"))
        assertEquals(0.0, SeriesPlanner.overlapCoefficient("", "alpha beta"))
        assertEquals(0.0, SeriesPlanner.overlapCoefficient("de la el", "alpha beta"))
    }

    @Test
    fun `content tokens drop stopwords and short non-numeric tokens`() {
        assertEquals(
            listOf("habito", "42", "dias", "mentalidad"),
            SeriesPlanner.contentTokens("El hábito de 42 días y la mentalidad"),
        )
        assertEquals(
            listOf("uno"),
            SeriesPlanner.contentTokens("un de uno"),
        )
    }

    @Test
    fun `new topic matches episodes over the threshold in file order`() {
        val matches = SeriesPlanner().matchNewTopic(
            topic = "alpha beta gamma delta",
            series = listOf(seriesA()),
        )

        // seriesA EP3 topic is identical (1.0); no other episode topic
        // shares tokens.
        assertEquals(1, matches.size)
        assertEquals(3, matches.single().episodeN)
        assertEquals(1.0, matches.single().overlap)
        assertEquals("Rutina diaria", matches.single().seriesName)
        assertEquals("acc-a", matches.single().account)
    }

    @Test
    fun `readSeries parses legacy series files and skips malformed ones`() {
        val seriesDir = fabrica().resolve("series")
        Files.createDirectories(seriesDir)
        Files.writeString(
            seriesDir.resolve("rutina.yml"),
            """
            cuenta: acc-a
            nombre: Rutina diaria
            premisa: Un habito por episodio
            episodios:
              - n: 1
                tema: tema uno
                guion_slug: uno-acc-a
                publicado: true
              - n: 2
                tema: tema dos
            """.trimIndent(),
        )
        Files.writeString(seriesDir.resolve("rota.yml"), "cuenta: [roto")

        val series = SeriesPlanner().readSeries(root)

        assertEquals(1, series.size)
        val entry = series.single()
        assertEquals("rutina.yml", entry.file)
        assertEquals("acc-a", entry.account)
        assertEquals("Rutina diaria", entry.name)
        assertEquals(2, entry.episodes.size)
        assertEquals("uno-acc-a", entry.episodes[0].slug)
        assertEquals(true, entry.episodes[0].published)
        assertEquals(null, entry.episodes[1].slug)
        assertEquals(false, entry.episodes[1].published)
    }
}
