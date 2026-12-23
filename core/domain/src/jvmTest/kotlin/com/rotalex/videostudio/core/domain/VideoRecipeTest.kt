package com.rotalex.videostudio.core.domain

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VideoRecipeTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `recipe defaults carry schema version one and null absences`() {
        val recipe =
            VideoRecipe(
                slug = "demo",
                account = "cuenta1",
                style = "concept-drop",
                topic = "Atención",
                engineVersion = "dev",
                createdAt = 42L,
            )

        assertEquals(1, recipe.schemaVersion)
        assertEquals(VideoRecipe.SCHEMA_VERSION, recipe.schemaVersion)
        assertNull(recipe.scriptFile)
        assertNull(recipe.scriptSha256)
        assertNull(recipe.hookText)
        assertNull(recipe.durationS)
        assertEquals(emptyList(), recipe.beats)
        assertNull(recipe.voiceId)
        assertNull(recipe.voiceWpm)
        assertNull(recipe.voiceSpeed)
        assertNull(recipe.musicTrack)
        assertNull(recipe.musicLicense)
    }

    @Test
    fun `recipe beat defaults follow the domain beat conventions`() {
        val beat = RecipeBeat(id = "cta", role = "cta", tIn = 25.0, tOut = 30.0)

        assertNull(beat.onScreen)
        assertEquals(emptyMap(), beat.cardParams)
        assertNull(beat.continuityKey)
        assertEquals("cta", beat.component1())
        assertEquals(25.0, beat.component3())
    }

    @Test
    fun `recipe survives a serialization round trip and unknown future fields`() {
        val recipe =
            VideoRecipe(
                slug = "demo",
                account = "cuenta1",
                style = "concept-drop",
                topic = "Atención",
                scriptFile = "guion-demo.yaml",
                scriptSha256 = "abc123",
                hookText = "Gancho",
                durationS = 30.0,
                beats = listOf(RecipeBeat(id = "definicion", role = "Definición", tIn = 0.0, tOut = 3.0)),
                voiceId = "voz-1",
                voiceWpm = 155.0,
                voiceSpeed = 1.1,
                engineVersion = "0.5.0",
                createdAt = 7L,
            )

        val encoded = json.encodeToString(recipe)
        assertTrue(encoded.contains("\"schemaVersion\":1"), encoded)
        assertEquals(recipe, json.decodeFromString<VideoRecipe>(encoded))

        val withFutureField = encoded.dropLast(1) + ",\"futureField\":true}"
        assertEquals(recipe, json.decodeFromString<VideoRecipe>(withFutureField))

        val copy = recipe.copy(topic = "Otro tema")
        assertEquals("Otro tema", copy.topic)
        assertTrue(copy.toString().contains("demo"))
        assertEquals(recipe.hashCode(), recipe.copy().hashCode())
    }
}
