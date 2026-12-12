package com.rotalex.videostudio.core.engine.mediakit

import com.rotalex.videostudio.core.engine.identity.IdentityBibleInput
import com.rotalex.videostudio.core.engine.series.SeriesEpisodeInput
import com.rotalex.videostudio.core.engine.series.SeriesInput
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class MediaKitGeneratorTest {

    @TempDir
    lateinit var root: Path

    private val generator = MediaKitGenerator()

    private fun account() = MediaKitAccountInput(
        id = "acc-a",
        seed = "#C62828",
        bio = "Una bio de prueba para la cuenta con texto suficiente para envolver en dos lineas de documento.",
        offer = "Curso completo",
        schedule = "18:00",
        hashtags = listOf("estoico", "rutina"),
    )

    private fun bible() = IdentityBibleInput(
        tone = "seco y directo",
        treatment = "voseo",
        preferredVocab = listOf("constancia", "sistema"),
    )

    private fun series() = SeriesInput(
        file = "acc-a.yml",
        account = "acc-a",
        name = "Rutina diaria",
        premise = "Un habito por episodio, sin humo.",
        episodes = listOf(
            SeriesEpisodeInput(n = 1, topic = "tema uno", slug = "uno-acc-a"),
            SeriesEpisodeInput(n = 2, topic = "tema dos"),
        ),
    )

    @Test
    fun `render is byte deterministic and carries the legacy sections`() {
        val tokens = mapOf(
            "primary" to "#C62828",
            "surface" to "#FAF8FF",
            "primary-container" to "#FFDAD6",
        )

        val first = generator.render(account(), bible(), tokens, series(), MediaKitMetrics(3, 12500, 55.5), "2026-12-12")
        val second = generator.render(account(), bible(), tokens, series(), MediaKitMetrics(3, 12500, 55.5), "2026-12-12")

        assertTrue(first.contentEquals(second))
        val text = String(first, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4"), text.take(20))
        assertTrue(text.contains("/Title (Media kit"), text)
        assertTrue(text.contains("@acc-a"), text)
        assertTrue(text.contains("What this account is"), text)
        assertTrue(text.contains("Current offer: Curso completo"), text)
        assertTrue(text.contains("#C62828"), text)
        assertTrue(text.contains("Active series:"), text)
        assertTrue(text.contains("EP1"), text)
        assertTrue(text.contains("published"), text)
        assertTrue(text.contains("in production"), text)
        assertTrue(text.contains("3 published videos"), text)
        assertTrue(text.contains("12.500 total views"), text)
        assertTrue(text.contains("average retention 55.5%"), text)
        assertTrue(text.contains("How we publish"), text)
    }

    @Test
    fun `render without metrics or series degrades gracefully`() {
        val pdf = generator.render(
            account(),
            IdentityBibleInput(),
            tokens = emptyMap(),
            series = null,
            metrics = null,
            generatedOn = "2026-12-12",
        )
        val text = String(pdf, Charsets.ISO_8859_1)
        assertTrue(text.contains("Active series: \\(none declared\\)"), text)
        assertTrue(text.contains("verifiable metrics available on request"), text)
        assertTrue(text.contains("0.53 0.53 0.53 rg"), text)
    }

    @Test
    fun `wrap text honors width and hard-splits long words`() {
        val lines = generator.wrapText("uno dos tres cuatro cinco seis", width = 12)
        assertEquals(listOf("uno dos tres", "cuatro cinco", "seis"), lines)

        val long = generator.wrapText("a".repeat(25), width = 10)
        assertEquals(listOf("a".repeat(10), "a".repeat(10), "aaaaa"), long)
        assertTrue(generator.wrapText("   ", 100).isEmpty())
    }

    @Test
    fun `tokens prefer dark scheme over light`() {
        val dir = root.resolve("download/color-pack/acc-a")
        Files.createDirectories(dir)
        Files.writeString(
            dir.resolve("tokens.json"),
            """{"light": {"primary": "#111111"}, "dark": {"primary": "#222222"}}""",
        )

        val tokens = generator.tokensOf(root, "acc-a")
        assertEquals("#222222", tokens["primary"])
        assertTrue(generator.tokensOf(root, "ghost").isEmpty())
    }

    @Test
    fun `metrics aggregate only the account rows via publish kits`() {
        val fabrica = root.resolve("fabrica-guiones")
        val metricas = fabrica.resolve("metricas")
        Files.createDirectories(metricas)
        Files.writeString(
            metricas.resolve("metricas.csv"),
            """
            fecha,slug,plataforma,views,likes,comentarios,compartidos,retencion_pct,fuente
            2026-11-23,uno-acc-a,tiktok,1000,0,0,0,60,yt
            2026-11-24,dos-acc-a,tiktok,3000,0,0,0,40,yt
            2026-11-25,tres-acc-b,tiktok,9999,0,0,0,99,yt
            """.trimIndent(),
        )
        val kitDir = fabrica.resolve("salidas/uno-acc-a/publish")
        Files.createDirectories(kitDir)
        Files.writeString(
            kitDir.resolve("publish-kit.json"),
            """{"slug": "uno-acc-a", "cuenta": "acc-a"}""",
        )
        val kitDir2 = fabrica.resolve("salidas/dos-acc-a/publish")
        Files.createDirectories(kitDir2)
        Files.writeString(
            kitDir2.resolve("publish-kit.json"),
            """{"slug": "dos-acc-a", "cuenta": "acc-a"}""",
        )

        val accounts = generator.kitAccounts(root)
        assertEquals(mapOf("uno-acc-a" to "acc-a", "dos-acc-a" to "acc-a"), accounts)

        val metrics = generator.metricsOf(root, "acc-a", accounts)!!
        assertEquals(2, metrics.videos)
        assertEquals(4000L, metrics.views)
        assertEquals(50.0, metrics.retProm)
        assertEquals(null, generator.metricsOf(root, "acc-b", accounts))
    }

    @Test
    fun `pdf escapes literal strings and stays valid on odd characters`() {
        val pdf = SimplePdf.build(
            title = "T (x) \\ y",
            author = "a",
            subject = "s",
            creator = "c",
            contentStream = "BT /F1 12 Tf (hola \\(mundo\\)) Tj ET",
        )
        val text = String(pdf, Charsets.ISO_8859_1)
        assertTrue(text.contains("/Title (T \\(x\\) \\\\ y)"), text)
        assertTrue(text.trimEnd().endsWith("%%EOF"), text.takeLast(30))
        assertTrue(text.contains("xref"), text)
    }
}
