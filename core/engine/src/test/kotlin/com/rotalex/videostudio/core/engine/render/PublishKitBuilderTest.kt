package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Publication
import com.rotalex.videostudio.core.domain.Script
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class PublishKitBuilderTest {
    @TempDir
    lateinit var temp: Path

    private val builder = PublishKitBuilder()

    private fun beat(id: String, voice: String, onText: String = ""): Beat = Beat(
        id = id,
        role = id,
        voice = voice,
        onText = onText,
    )

    private fun script(
        beats: List<Beat> = listOf(
            beat(
                "hook-num",
                voice = "El 92 se evapora en 48 horas. Segunda frase del hook.",
                onText = "92%",
            ),
            beat(
                "dato-2",
                voice = "De cada diez que arrancan, nueve no llegan a la semana dos. Extra final.",
            ),
            beat("cierre", voice = "La diferencia no la hace aprender más rápido."),
            beat(
                "cta",
                voice = "Elegí un número, escribilo y aplicá el registro hoy. Guardalo para cuando lo necesites.",
            ),
        ),
    ): Script = Script(
        style = "stat-rush",
        account = "mentalidad_feroz",
        duration = 34.333,
        topic = "Los números del abandono",
        beats = beats,
    )

    private fun publication(schedule: String = "07:30") = Publication(
        schedule = schedule,
        captionTone = "directo",
        hashtags = listOf("mentalidadferoz", "disciplina"),
    )

    private fun packageDir(): Path {
        val pkg = Files.createDirectories(temp.resolve("pkg"))
        val posters = Files.createDirectories(pkg.resolve("posters"))
        Files.writeString(posters.resolve("cover-stat.png"), "png")
        Files.writeString(posters.resolve("endcard-follow.png"), "png")
        return pkg
    }

    @Test
    fun `builds the three platform captions from real script text`() {
        val result = builder.build(
            script = script(),
            slug = "stat-rush-feroz",
            scriptSha256 = "abc123",
            packageDir = packageDir(),
            durationS = 34.333,
            publication = publication(),
        )

        assertEquals(
            "92%\n" +
                "De cada diez que arrancan, nueve no llegan a la semana dos.\n" +
                "Elegí un número, escribilo y aplicá el registro hoy.\n" +
                "#mentalidadferoz #disciplina",
            result.tiktok,
        )
        assertEquals(
            "El 92 se evapora en 48 horas. Segunda frase del hook.\n" +
                "De cada diez que arrancan, nueve no llegan a la semana dos.\n" +
                "Elegí un número, escribilo y aplicá el registro hoy. " +
                "Guardalo para cuando lo necesites.\n" +
                "#mentalidadferoz #disciplina",
            result.reels,
        )
        assertEquals("92%", result.shortsTitle)
        assertEquals(
            "De cada diez que arrancan, nueve no llegan a la semana dos.\n" +
                "Elegí un número, escribilo y aplicá el registro hoy.\n" +
                "#mentalidadferoz #disciplina",
            result.shortsDescription,
        )

        val kit = result.kit
        assertEquals("stat-rush-feroz", kit.slug)
        assertEquals("abc123", kit.scriptSha256)
        assertEquals("mentalidad_feroz", kit.account)
        assertEquals("stat-rush", kit.style)
        assertEquals("Los números del abandono", kit.topic)
        assertEquals(34.333, kit.durationS)
        assertEquals(
            listOf(
                "salidas/stat-rush-feroz/posters/cover-stat.png",
                "salidas/stat-rush-feroz/posters/endcard-follow.png",
            ),
            kit.files.covers,
        )
        assertEquals("salidas/stat-rush-feroz/render.mp4", kit.files.video)
        assertEquals("salidas/stat-rush-feroz/captions.srt", kit.files.captionsSrt)
        assertEquals("07:30", kit.platforms.tiktok.schedule)
        assertEquals("08:00", kit.platforms.instagramReels.schedule)
        assertEquals("08:30", kit.platforms.youtubeShorts.schedule)
        assertEquals(2200, kit.platforms.tiktok.charLimit)
        assertEquals(100, kit.platforms.youtubeShorts.titleCharLimit)
        assertEquals("directo", kit.captionTone)
        assertTrue(kit.checklist.isNotEmpty())
    }

    @Test
    fun `schedules wrap past midnight`() {
        val result = builder.build(
            script = script(),
            slug = "s",
            scriptSha256 = "x",
            packageDir = packageDir(),
            durationS = 34.333,
            publication = publication(schedule = "23:45"),
        )

        assertEquals("23:45", result.kit.platforms.tiktok.schedule)
        assertEquals("00:15", result.kit.platforms.instagramReels.schedule)
        assertEquals("00:45", result.kit.platforms.youtubeShorts.schedule)
    }

    @Test
    fun `missing publication falls back to legacy defaults`() {
        val result = builder.build(
            script = script(),
            slug = "s",
            scriptSha256 = "x",
            packageDir = packageDir(),
            durationS = 34.333,
            publication = null,
        )

        assertEquals("09:00", result.kit.platforms.tiktok.schedule)
        assertTrue(result.kit.hashtags.isEmpty())
        assertEquals("", result.kit.captionTone)
        assertFalse(result.tiktok.contains("#"))
    }

    @Test
    fun `caption over the limit fails naming the file`() {
        val longCta = beat("cta", voice = "palabra ".repeat(400).trim())
        val script = script(
            beats = listOf(
                beat("hook-num", voice = "El 92 se evapora.", onText = "92%"),
                longCta,
            ),
        )

        val error = assertFailsWith<IllegalArgumentException> {
            builder.build(
                script = script,
                slug = "s",
                scriptSha256 = "x",
                packageDir = packageDir(),
                durationS = 1.0,
                publication = publication(),
            )
        }

        assertTrue(error.message!!.contains("caption-tiktok.txt"), error.message)
        assertTrue(error.message!!.contains("2200"), error.message)
    }

    @Test
    fun `package finder matches manifest sha`() {
        val salidas = Files.createDirectories(temp.resolve("salidas"))
        val pkgA = Files.createDirectories(salidas.resolve("pkg-a"))
        val pkgB = Files.createDirectories(salidas.resolve("pkg-b"))
        Files.writeString(pkgA.resolve("manifest.json"), """{"guion":{"sha256":"aaa"}}""")
        Files.writeString(pkgB.resolve("manifest.json"), """{"guion":{"sha256":"bbb"}}""")

        assertEquals(pkgB, PublishKitBuilder.findPackageBySha(salidas, "bbb"))
        assertNull(PublishKitBuilder.findPackageBySha(salidas, "zzz"))
    }
}
