package com.rotalex.videostudio.core.domain

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AccountModelTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `account defaults match the legacy recipe and band`() {
        val account =
            Account(
                id = "demo",
                label = "Demo",
                seed = "#7C3AED",
                variant = "tonal-spot",
                voiceId = "em_alex",
            )

        assertEquals(AccountStatus.ACTIVE, account.status)
        assertEquals("default", account.recipe.name)
        assertEquals(0.33, account.recipe.retiming.gapS, 1e-9)
        assertEquals("percusion", account.band.style)
        assertEquals(-18.0, account.band.gainDb, 1e-9)
        assertEquals(listOf("hook", "cta"), account.band.sfx)
        assertEquals(null, account.publication)
        assertEquals(null, account.personality)
    }

    @Test
    fun `account serializes canonical english keys`() {
        val account =
            Account(
                id = "demo",
                label = "Demo",
                seed = "#7C3AED",
                variant = "tonal-spot",
                voiceId = "em_alex",
            )

        val encoded = json.encodeToString(account)

        assertTrue(encoded.contains("\"voice\":\"em_alex\""), encoded)
        assertTrue(encoded.contains("\"gap_s\":0.33"), encoded)
        assertTrue(encoded.contains("\"gain_db\":-18.0"), encoded)
        assertTrue(encoded.contains("\"active\""), encoded)
    }

    @Test
    fun `account round-trips through json`() {
        val stacking =
            Stacking(target = "hook", card = "host/follow-cta")
        val account =
            Account(
                id = "demo",
                label = "Demo",
                seed = "#7C3AED",
                variant = "tonal-spot",
                personality = "estoico",
                voiceId = "em_alex",
                recipe = Recipe(name = "hook", stacking = listOf(stacking)),
                band = Band(style = "pad", gainDb = -12.0),
                publication =
                    Publication(schedule = "07:30", captionTone = "direct", hashtags = listOf("viral")),
                status = AccountStatus.PAUSED,
            )

        val decoded = json.decodeFromString<Account>(json.encodeToString(account))

        assertEquals(account, decoded)
    }

    @Test
    fun `validation result defaults to empty findings`() {
        val result = AccountValidation(valid = true)

        assertTrue(result.valid)
        assertTrue(result.errors.isEmpty())
        assertTrue(result.warnings.isEmpty())
        assertEquals(AccountValidation(false, listOf("boom")), AccountValidation(false, listOf("boom")))
    }
}
