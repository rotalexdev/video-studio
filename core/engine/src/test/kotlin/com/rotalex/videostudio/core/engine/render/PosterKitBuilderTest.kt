package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.PosterKind
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.render.posters.PosterKitBuilder
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class PosterKitBuilderTest {

    @TempDir
    lateinit var temp: Path

    private val builder = PosterKitBuilder()
    private val theme = ThemeTokensLoader().loadBundled("mentalidad_feroz")

    private fun script(beats: List<Beat> = listOf(
        Beat(
            id = "hook",
            role = "Hook",
            tIn = 0.0,
            tOut = 2.5,
            onText = "EL 92% SE EVAPORA EN 48 HORAS",
            voice = "El noventa y dos por ciento abandona antes temprano",
        ),
        Beat(
            id = "cta",
            role = "CTA",
            tIn = 2.5,
            tOut = 4.0,
            voice = "Elegí un número, escribilo y aplicá el registro hoy. Guardalo.",
        ),
    )): Script = Script(
        style = "stat-rush",
        account = "mentalidad_feroz",
        duration = 4.0,
        topic = "Datos",
        beats = beats,
    )

    @Test
    fun `buildAll writes the six template posters with canonical names`() {
        val results = builder.buildAll(script(), theme, temp)

        assertEquals(
            listOf(
                "cover-statement.png",
                "cover-question.png",
                "stat-hero.png",
                "quote-poster.png",
                "endcard-follow.png",
                "endcard-list.png",
            ),
            results.map { Path.of(it.path).fileName.toString() },
        )
        assertEquals(PosterKind.COVER_STATEMENT, results[0].kind)
        assertEquals(PosterKind.COVER_QUESTION, results[1].kind)
        assertEquals(PosterKind.STAT_HERO, results[2].kind)
        assertEquals(PosterKind.QUOTE_POSTER, results[3].kind)
        assertEquals(PosterKind.ENDCARD_FOLLOW, results[4].kind)
        assertEquals(PosterKind.ENDCARD_LIST, results[5].kind)
        results.forEach { assertTrue(Files.isRegularFile(Path.of(it.path)), it.path) }
    }

    @Test
    fun `template dimensions follow their aspects`() {
        val statement = builder.renderCoverStatement(script(), theme, temp.resolve("s.png"))
        val quote = builder.renderQuotePoster(script(), theme, temp.resolve("q.png"))

        assertEquals(1080 to 1920, pngDimensions(Path.of(statement.path)))
        assertEquals(1080 to 1080, pngDimensions(Path.of(quote.path)))
    }

    @Test
    fun `beatless script is rejected`() {
        val empty = script(beats = emptyList())

        assertFailsWith<IllegalArgumentException> {
            builder.buildAll(empty, theme, temp)
        }
        assertFailsWith<IllegalArgumentException> {
            builder.renderQuotePoster(empty, theme, temp.resolve("q.png"))
        }
    }

    private fun pngDimensions(path: Path): Pair<Int, Int> {
        val bytes = Files.readAllBytes(path)
        require(bytes.size >= 24)
        val buffer = ByteBuffer.wrap(bytes)
        return buffer.getInt(16) to buffer.getInt(20)
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun headless() {
            System.setProperty("java.awt.headless", "true")
        }
    }
}
