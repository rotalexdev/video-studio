package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.PosterKind
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class PosterSourceGeneratorTest {

    private val generator = PosterSourceGenerator()

    private val roles = linkedMapOf(
        "surface" to "#271816",
        "primary" to "#FFB4AC",
        "primary-container" to "#66231E",
    )

    @Test
    fun `generated source calls the template with embedded palette`() {
        val content = generator.generate(
            kind = PosterKind.COVER_STATEMENT,
            fields = mapOf(
                "statement" to "EL 92% SE EVAPORA",
                "sub" to "En 48 horas.",
                "kicker" to "MENTALIDAD FEROZ",
                "handle" to "@mentalidad.feroz",
            ),
            paletteRoles = roles,
        )

        assertTrue(content.contains("import com.rotalex.videostudio.render.posters.CoverStatementPoster"))
        assertTrue(content.contains("CoverStatementPoster("))
        assertTrue(content.contains("statement = \"EL 92% SE EVAPORA\""))
        assertTrue(content.contains("\"primary-container\" to \"#66231E\""))
        assertTrue(content.contains("@Preview(widthDp = 270, heightDp = 480, showBackground = true)"))
    }

    @Test
    fun `quote poster generates a square preview`() {
        val content = generator.generate(
            kind = PosterKind.QUOTE_POSTER,
            fields = mapOf(
                "quote" to "El \"sistema\" no falla.",
                "author" to "MENTALIDAD FEROZ",
                "kicker" to "MENTALIDAD FEROZ",
                "handle" to "@mentalidad.feroz",
            ),
            paletteRoles = roles,
        )

        assertTrue(content.contains("QuotePoster("))
        assertTrue(content.contains("@Preview(widthDp = 270, heightDp = 270, showBackground = true)"))
        assertTrue(content.contains("quote = \"El \\\"sistema\\\" no falla.\""), content)
    }

    @Test
    fun `every kind maps to its template composable`() {
        val expected = mapOf(
            PosterKind.STATEMENT to "CoverStatementPoster(",
            PosterKind.COVER_STATEMENT to "CoverStatementPoster(",
            PosterKind.COVER_QUESTION to "CoverQuestionPoster(",
            PosterKind.STAT_HERO to "StatHeroPoster(",
            PosterKind.QUOTE_POSTER to "QuotePoster(",
            PosterKind.ENDCARD_FOLLOW to "EndcardFollowPoster(",
            PosterKind.ENDCARD_LIST to "EndcardListPoster(",
        )

        val allFields = listOf(
            "statement", "sub", "question", "answer", "value", "suffix", "label",
            "percent", "delta", "deltaUp", "quote", "author", "title", "items",
            "button", "initial", "tease", "kicker", "handle",
        ).associateWith { "x" }

        for ((kind, call) in expected) {
            val content = generator.generate(kind, allFields, roles)
            assertTrue(content.contains(call), "$kind should call $call")
        }
    }

    @Test
    fun `missing required field fails`() {
        assertFailsWith<IllegalArgumentException> {
            generator.generate(PosterKind.COVER_STATEMENT, emptyMap(), roles)
        }
    }

    @Test
    fun `palette roles keep canonical order and drop unknowns`() {
        val content = generator.generate(
            kind = PosterKind.ENDCARD_FOLLOW,
            fields = mapOf(
                "initial" to "M",
                "handle" to "@mentalidad.feroz",
                "tease" to "PARTE 2",
            ),
            paletteRoles = linkedMapOf(
                "primary-container" to "#66231E",
                "bogus-role" to "#000000",
                "surface" to "#271816",
            ),
        )

        val surfaceIndex = content.indexOf("\"surface\" to \"#271816\"")
        val primaryIndex = content.indexOf("\"primary-container\" to \"#66231E\"")
        assertEquals(-1, content.indexOf("bogus-role"))
        assertTrue(surfaceIndex in 0 until primaryIndex, content)
    }
}
