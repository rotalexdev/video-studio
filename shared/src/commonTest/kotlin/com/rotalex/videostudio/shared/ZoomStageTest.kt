package com.rotalex.videostudio.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class ZoomStageTest {
    @Test
    fun stageHeightScalesTheDesignHeight() {
        assertEquals(480f, stageHeightDp(1f), 1e-6f)
        assertEquals(960f, stageHeightDp(2f), 1e-6f)
        assertEquals(240f, stageHeightDp(0.5f), 1e-6f)
        assertEquals(600f, stageHeightDp(1.25f), 1e-6f)
    }

    @Test
    fun stageHeightClampsToTheEditorZoomRange() {
        assertEquals(120f, stageHeightDp(0.01f), 1e-6f)
        assertEquals(120f, stageHeightDp(MIN_ZOOM), 1e-6f)
        assertEquals(1920f, stageHeightDp(MAX_ZOOM), 1e-6f)
        assertEquals(1920f, stageHeightDp(99f), 1e-6f)
    }
}
