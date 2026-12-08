package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.PosterKind
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.render.posters.PostersBuilder
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class PostersBuilderTest {
    @TempDir
    lateinit var temp: Path

    private val builder = PostersBuilder()
    private val theme = ThemeTokensLoader().loadBundled("mentalidad_feroz")

    private fun script(beats: List<Beat> = listOf(
        Beat(
            id = "hook",
            role = "Hook",
            tIn = 0.0,
            tOut = 2.5,
            onText = "EL 92 SE EVAPORA EN 48 HORAS",
            voice = "El noventa y dos por ciento abandona antes temprano",
        ),
        Beat(
            id = "cta",
            role = "CTA",
            tIn = 2.5,
            tOut = 4.0,
            voice = "Elegí un número, escribilo y aplicá el registro hoy. Guardalo para cuando lo necesites.",
        ),
    )): Script = Script(
        style = "stat-rush",
        account = "mentalidad_feroz",
        duration = 4.0,
        topic = "Datos",
        beats = beats,
    )

    @Test
    fun `statement cover is a 1080x1920 png`() {
        val out = temp.resolve("cover-stat.png")

        val result = builder.renderStatementCover(script(), theme, out)

        assertEquals(PosterKind.STATEMENT, result.kind)
        assertEquals(out.toString(), result.path)
        assertEquals(1080, result.width)
        assertEquals(1920, result.height)
        assertTrue(Files.isRegularFile(out))
        assertEquals(1080 to 1920, pngDimensions(out))
    }

    @Test
    fun `endcard follow is a 1080x1920 png`() {
        val out = temp.resolve("endcard-follow.png")

        val result = builder.renderEndcardFollow(script(), theme, out)

        assertEquals(PosterKind.ENDCARD_FOLLOW, result.kind)
        assertEquals(out.toString(), result.path)
        assertEquals(1080, result.width)
        assertEquals(1920, result.height)
        assertTrue(Files.isRegularFile(out))
        assertEquals(1080 to 1920, pngDimensions(out))
    }

    @Test
    fun `square variant keeps deterministic 1080x1080 dimensions`() {
        val first = temp.resolve("cover-a.png")
        val second = temp.resolve("cover-b.png")

        val firstResult = builder.renderStatementCover(script(), theme, first, width = 1080, height = 1080)
        val secondResult = builder.renderStatementCover(script(), theme, second, width = 1080, height = 1080)

        assertEquals(1080 to 1080, pngDimensions(first))
        assertEquals(1080 to 1080, pngDimensions(second))
        assertEquals(firstResult.width, secondResult.width)
        assertEquals(firstResult.height, secondResult.height)
    }

    @Test
    fun `script missing beats fails with illegal argument`() {
        val empty = script(beats = emptyList())
        val statementOut = temp.resolve("cover-stat.png")
        val endcardOut = temp.resolve("endcard-follow.png")

        assertFailsWith<IllegalArgumentException> {
            builder.renderStatementCover(empty, theme, statementOut)
        }
        assertFailsWith<IllegalArgumentException> {
            builder.renderEndcardFollow(empty, theme, endcardOut)
        }
        assertTrue(!Files.exists(statementOut))
        assertTrue(!Files.exists(endcardOut))
    }

    @Test
    fun `buildAll writes both posters with the canonical file names`() {
        val results = builder.buildAll(script(), theme, temp)

        assertEquals(
            listOf(PosterKind.STATEMENT, PosterKind.ENDCARD_FOLLOW),
            results.map { it.kind },
        )
        assertEquals(1080 to 1920, pngDimensions(temp.resolve("cover-stat.png")))
        assertEquals(1080 to 1920, pngDimensions(temp.resolve("endcard-follow.png")))
    }

    private fun pngDimensions(path: Path): Pair<Int, Int> {
        val bytes = Files.readAllBytes(path)
        assertTrue(bytes.size > 24, "png too small: ${bytes.size}")
        val header = bytes.copyOfRange(0, 8)
        assertTrue(header.contentEquals(PNG_SIGNATURE), "not a png: $path")
        val buffer = ByteBuffer.wrap(bytes)
        val width = buffer.getInt(16)
        val height = buffer.getInt(20)
        return width to height
    }

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

        @JvmStatic
        @BeforeAll
        fun headless() {
            System.setProperty("java.awt.headless", "true")
        }
    }
}
