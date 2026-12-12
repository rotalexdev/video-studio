package com.rotalex.videostudio.core.engine.bio

import com.rotalex.videostudio.core.domain.BioEpisode
import com.rotalex.videostudio.core.engine.series.SeriesEpisodeInput
import com.rotalex.videostudio.core.engine.series.SeriesInput
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class BioPageGeneratorTest {

    @TempDir
    lateinit var root: Path

    private val generator = BioPageGenerator()

    private fun account(
        id: String = "acc-a",
        seed: String = "#C62828",
        block: BioBlockInput? = BioBlockInput(
            handle = "acc_a",
            bio = "Bio de la cuenta",
            offer = "Curso completo",
        ),
    ) = BioAccountInput(id = id, seed = seed, block = block)

    @Test
    fun `findings flag missing blocks and missing fields`() {
        val findings = generator.bioFindings(
            listOf(
                account(block = null),
                account(id = "acc-b", block = BioBlockInput(handle = "h", bio = null, offer = " ")),
                account(id = "acc-c"),
            ),
        )

        assertEquals(
            listOf("B1-bio-block", "B2-bio-campo", "B2-bio-campo"),
            findings.map { it.rule },
        )
        assertTrue(findings[0].detail.contains("acc-a"), findings[0].detail)
        assertTrue(findings[1].detail.contains("\"bio\""), findings[1].detail)
        assertTrue(findings[2].detail.contains("\"offer\""), findings[2].detail)
        assertTrue(findings.all { it.severity == "FAIL" })
    }

    @Test
    fun `html renders seed handle offer platforms episodes and cross links`() {
        val html = generator.htmlFor(
            account = account(),
            block = account().block!!,
            episodes = listOf(
                BioEpisode(n = 1, topic = "tema uno", slug = "uno-acc-a", currentPackage = true),
                BioEpisode(n = 2, topic = "tema dos", slug = "dos-acc-a", currentPackage = false),
                BioEpisode(n = 3, topic = "tema tres"),
            ),
            others = listOf(BioCrossLink(name = "acc-b", handle = "acc_b")),
        )

        assertTrue(html.contains("--acc: #C62828"), html)
        assertTrue(html.contains("<title>@acc_a</title>"), html)
        assertTrue(html.contains("https://www.tiktok.com/@acc_a"), html)
        assertTrue(html.contains("https://www.instagram.com/acc_a"), html)
        assertTrue(html.contains("https://www.youtube.com/@acc_a"), html)
        assertTrue(html.contains("Curso completo"), html)
        assertTrue(html.contains("EP1.</b> tema uno · package ready"), html)
        assertTrue(html.contains("EP2.</b> tema dos · in production"), html)
        assertTrue(html.contains("EP3.</b> tema tres</div>"), html)
        assertTrue(html.contains("acc-b <span>@acc_b</span>"), html)
        assertTrue(html.contains("A"), html) // avatar initial
    }

    @Test
    fun `html escapes operator data and handles empty sections`() {
        val dangerous = BioBlockInput(
            handle = "a<b",
            bio = "bio con <script>alert(1)</script>",
            offer = "oferta & especial",
        )
        val html = generator.htmlFor(
            account = account(seed = ""),
            block = dangerous,
            episodes = emptyList(),
            others = emptyList(),
        )

        assertTrue(!html.contains("<script>alert"), html)
        assertTrue(html.contains("&lt;script&gt;"), html)
        assertTrue(html.contains("oferta &amp; especial"), html)
        assertTrue(html.contains("--acc: #333333"), html)
        assertTrue(html.contains("(series to define)"), html)
        assertTrue(html.contains("(single-account matrix)"), html)
    }

    @Test
    fun `episodes resolve freshness from script and package shas`() {
        val series = listOf(
            SeriesInput(
                file = "acc-a.yml",
                account = "acc-a",
                name = "Rutina",
                episodes = listOf(
                    SeriesEpisodeInput(n = 1, topic = "uno", slug = "uno-acc-a"),
                    SeriesEpisodeInput(n = 2, topic = "dos", slug = "dos-acc-a"),
                    SeriesEpisodeInput(n = 3, topic = "tres"),
                ),
            ),
            SeriesInput(
                file = "acc-b.yml",
                account = "acc-b",
                name = "Otra",
                episodes = listOf(SeriesEpisodeInput(n = 1, topic = "x", slug = "x-acc-b")),
            ),
        )

        val episodes = generator.episodesOf(
            account = "acc-a",
            series = series,
            scriptShaBySlug = mapOf("uno-acc-a" to "sha-uno", "dos-acc-a" to "sha-dos"),
            packageShas = setOf("sha-uno"),
        )

        assertEquals(3, episodes.size)
        assertEquals(true, episodes[0].currentPackage)
        assertEquals(false, episodes[1].currentPackage)
        assertEquals(null, episodes[2].slug)
        assertTrue(generator.episodesOf("ghost", series, emptyMap(), emptySet()).isEmpty())
    }

    @Test
    fun `legacy bios parse handle bio and offer`() {
        val fabrica = root.resolve("fabrica-guiones")
        Files.createDirectories(fabrica)
        Files.writeString(
            fabrica.resolve("cuentas.yml"),
            """
            cuentas:
              - id: acc-a
            bio_por_cuenta:
              acc-a: { handle: acc_a, bio: "Bio texto", oferta: "Oferta texto" }
              acc-b: { handle: acc_b, bio: "Otra bio", oferta: "Otra oferta" }
            """.trimIndent(),
        )

        val bios = generator.readLegacyBios(root)!!

        assertEquals("acc_a", bios.getValue("acc-a").handle)
        assertEquals("Bio texto", bios.getValue("acc-a").bio)
        assertEquals("Oferta texto", bios.getValue("acc-a").offer)
        assertEquals("acc_b", bios.getValue("acc-b").handle)
        assertEquals(null, generator.readLegacyBios(root.resolve("missing")))
    }
}
