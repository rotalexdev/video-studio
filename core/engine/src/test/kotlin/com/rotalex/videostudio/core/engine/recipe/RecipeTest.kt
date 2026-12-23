package com.rotalex.videostudio.core.engine.recipe

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.VideoRecipe
import com.rotalex.videostudio.core.engine.manifest.ManifestEntry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecipeTest {
    @TempDir
    lateinit var temp: Path

    private fun script(
        account: String = "riqueza_mental",
        duration: Double? = 30.0,
        voiceWpm: Int? = 155,
        hookOnText: String = "",
        hookVoice: String = "Carga cognitiva: lo que procesa tu cabeza hoy.",
    ): Script =
        Script(
            style = "concept-drop",
            account = account,
            duration = duration,
            voiceWpm = voiceWpm,
            topic = "Atención",
            beats =
                listOf(
                    Beat(
                        id = "definicion",
                        role = "Definición",
                        tIn = 0.0,
                        tOut = 3.0,
                        onScreen = "narrative/definition-card",
                        onText = hookOnText,
                        voice = hookVoice,
                        brollCue = "archive",
                        continuityKey = "hook-1",
                    ),
                    Beat(id = "cta", role = "cta", tIn = 25.0, tOut = 30.0, voice = "Seguí la cuenta."),
                ),
        )

    private fun entry(
        account: String = "riqueza_mental",
        durationS: Double? = 30.0,
        voiceWpm: Double? = 155.0,
    ): ManifestEntry =
        ManifestEntry(
            folder = "demo-folder",
            sha256 = "abc123",
            scriptFile = "guion-demo_riqueza_mental.yaml",
            account = account,
            durationS = durationS,
            voiceId = "voz-1",
            voiceSpeed = 1.1,
            voiceWpm = voiceWpm,
        )

    @Test
    fun `builder copies every field from script and manifest`() {
        val result =
            RecipeBuilder.build(
                script = script(hookOnText = "  "),
                entry = entry(),
                slug = "demo",
                engineVersion = "0.5.0",
                createdAt = 42L,
            )
        val recipe = result.recipe

        assertEquals(VideoRecipe.SCHEMA_VERSION, recipe.schemaVersion)
        assertEquals("demo", recipe.slug)
        assertEquals("riqueza_mental", recipe.account)
        assertEquals("concept-drop", recipe.style)
        assertEquals("Atención", recipe.topic)
        assertEquals("guion-demo_riqueza_mental.yaml", recipe.scriptFile)
        assertEquals("abc123", recipe.scriptSha256)
        assertEquals("Carga cognitiva: lo que procesa tu cabeza hoy.", recipe.hookText)
        assertEquals(30.0, recipe.durationS)
        assertEquals(2, recipe.beats.size)
        assertEquals("definicion", recipe.beats[0].id)
        assertEquals(3.0, recipe.beats[0].tOut)
        assertEquals("narrative/definition-card", recipe.beats[0].onScreen)
        assertEquals("hook-1", recipe.beats[0].continuityKey)
        assertEquals("voz-1", recipe.voiceId)
        assertEquals(155.0, recipe.voiceWpm)
        assertEquals(1.1, recipe.voiceSpeed)
        assertNull(recipe.musicTrack)
        assertNull(recipe.musicLicense)
        assertEquals("0.5.0", recipe.engineVersion)
        assertEquals(42L, recipe.createdAt)
        assertTrue(result.conflicts.isEmpty(), result.conflicts.toString())
    }

    @Test
    fun `absent source data stays null instead of invented values`() {
        val result =
            RecipeBuilder.build(
                script = Script(style = "concept-drop", account = "cuenta1", beats = emptyList()),
                entry =
                    ManifestEntry(
                        folder = "f",
                        sha256 = "sha",
                        scriptFile = "",
                        account = "",
                    ),
                slug = "s",
                engineVersion = "dev",
                createdAt = 7L,
            )
        val recipe = result.recipe

        assertNull(recipe.scriptFile)
        assertNull(recipe.hookText)
        assertNull(recipe.durationS)
        assertNull(recipe.voiceId)
        assertNull(recipe.voiceWpm)
        assertNull(recipe.voiceSpeed)
        assertNull(recipe.musicTrack)
        assertNull(recipe.musicLicense)
        assertEquals(emptyList(), recipe.beats)
        assertTrue(result.conflicts.isEmpty(), result.conflicts.toString())
    }

    @Test
    fun `script wins on conflict and every conflict is reported`() {
        val result =
            RecipeBuilder.build(
                script = script(account = "script-account", duration = 31.0, voiceWpm = 160),
                entry = entry(account = "manifest-account", durationS = 30.0, voiceWpm = 150.0),
                slug = "s",
                engineVersion = "dev",
                createdAt = 1L,
            )

        assertEquals("script-account", result.recipe.account)
        assertEquals(31.0, result.recipe.durationS)
        assertEquals(160.0, result.recipe.voiceWpm)
        assertEquals(3, result.conflicts.size)
        assertTrue(result.conflicts.any { it.startsWith("account:") }, result.conflicts.toString())
        assertTrue(result.conflicts.any { it.startsWith("durationS:") }, result.conflicts.toString())
        assertTrue(result.conflicts.any { it.startsWith("voiceWpm:") }, result.conflicts.toString())
    }

    private fun store(): RecipeStore = RecipeStore(temp.resolve("salidas"))

    private fun recipe(
        account: String,
        slug: String,
    ): VideoRecipe =
        VideoRecipe(
            slug = slug,
            account = account,
            style = "concept-drop",
            topic = "Tema",
            engineVersion = "dev",
            createdAt = 1L,
        )

    @Test
    fun `store roundtrip is atomic and leaves no temp files`() {
        val dir = temp.resolve("salidas").resolve("pkg-a")
        val store = store()
        val original = recipe("cuenta1", "demo")

        store.save(original, dir)

        assertEquals(RecipeRead.Found(original), store.readIn(dir))
        val names = Files.list(dir).use { stream -> stream.map { it.fileName.toString() }.toList() }
        assertEquals(listOf("recipe.json"), names)
    }

    @Test
    fun `missing recipe reads as typed absence not an empty recipe`() {
        assertEquals(RecipeRead.Missing, store().readIn(temp.resolve("nowhere")))
    }

    @Test
    fun `corrupt recipe reads as typed error and listAll throws`() {
        val dir = temp.resolve("salidas").resolve("pkg-broken")
        Files.createDirectories(dir)
        Files.writeString(dir.resolve("recipe.json"), "not json")
        val store = store()

        val read = store.readIn(dir)
        assertTrue(read is RecipeRead.Corrupt, "expected Corrupt, was $read")
        assertFailsWith<RecipeCorruptException> { store.listAll() }
    }

    @Test
    fun `unsupported schema version reads as corrupt`() {
        val dir = temp.resolve("salidas").resolve("pkg-new")
        Files.createDirectories(dir)
        val future = recipe("cuenta1", "demo").copy(schemaVersion = 99)
        Files.writeString(
            dir.resolve("recipe.json"),
            Json { encodeDefaults = true }.encodeToString(future) + "\n",
        )

        val read = store().readIn(dir)

        assertTrue(read is RecipeRead.Corrupt && read.detail.contains("99"), "was $read")
    }

    @Test
    fun `find joins by account and slug and lists sorted`() {
        val salidas = temp.resolve("salidas")
        val store = store()
        store.save(recipe("cuenta2", "demo"), salidas.resolve("pkg-2"))
        store.save(recipe("cuenta1", "demo"), salidas.resolve("pkg-1"))
        store.save(recipe("cuenta1", "aaa"), salidas.resolve("pkg-0"))

        val found = store.find("cuenta2", "demo")
        assertTrue(found is RecipeRead.Found && found.recipe.account == "cuenta2", "was $found")
        assertEquals(RecipeRead.Missing, store.find("cuenta1", "missing"))
        assertEquals(
            listOf("cuenta1/aaa", "cuenta1/demo", "cuenta2/demo"),
            store.listAll().map { "${it.account}/${it.slug}" },
        )
        assertEquals(2, store.findBySlug("demo").size)
    }
}
