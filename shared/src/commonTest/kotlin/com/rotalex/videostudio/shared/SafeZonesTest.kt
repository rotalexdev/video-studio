package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.StudioProject
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class SafeZonesTest {

    @Test
    fun platformZonesMatchLegacyPercentages() {
        val tiktok = PLATFORM_ZONES.getValue("tiktok")
        assertEquals(6.8, tiktok.topPct)
        assertEquals(25.2, tiktok.bottomPct)
        assertEquals(13.0, tiktok.rightPct)
        assertEquals(0.0, tiktok.leftPct)

        val reels = PLATFORM_ZONES.getValue("reels")
        assertEquals(14.0, reels.topPct)
        assertEquals(35.0, reels.bottomPct)
        assertEquals(6.0, reels.rightPct)

        val shorts = PLATFORM_ZONES.getValue("shorts")
        assertEquals(10.0, shorts.topPct)
        assertEquals(30.0, shorts.bottomPct)
        assertEquals(12.0, shorts.rightPct)

        assertEquals(setOf("tiktok", "reels", "shorts"), PLATFORM_ZONES.keys)
    }

    @Test
    fun safeRectInsetsByZones() {
        val rect = safeRectPct(PLATFORM_ZONES.getValue("tiktok"))

        assertEquals(6.8, rect.topPct)
        assertEquals(68.0, rect.heightPct)
        assertEquals(87.0, rect.widthPct)
        assertEquals(0.0, rect.leftPct)
    }

    @Test
    fun labelIncludesNameAndPixelHeights() {
        val label = safeZonesLabel("tiktok", widthPx = 1080, heightPx = 1920)

        assertTrue(label.contains("TikTok"), label)
        assertTrue(label.contains("130"), label)
        assertTrue(label.contains("483"), label) // 25.2% of 1920 truncated; legacy stage measured 484px at its own height
        assertTrue(label.contains("140"), label)
    }

    @Test
    fun platformStateAcceptsKnownIdsOnlyAndStaysClean() {
        val project = StudioProject(id = "demo", name = "Demo", account = "riqueza_mental")
        val loaded = StudioState().load(project)
        assertEquals("off", loaded.platform)

        val tiktok = loaded.setPlatform("tiktok")
        assertEquals("tiktok", tiktok.platform)
        assertTrue(!tiktok.dirty)
        assertTrue(tiktok.undoStack.isEmpty())

        val unknown = tiktok.setPlatform("vhs")
        assertEquals("tiktok", unknown.platform)

        val off = unknown.setPlatform("off")
        assertEquals("off", off.platform)
    }

    @Test
    fun unknownZoneLookupIsNull() {
        assertNull(PLATFORM_ZONES["off"])
        assertNull(PLATFORM_ZONES["vhs"])
    }
}
