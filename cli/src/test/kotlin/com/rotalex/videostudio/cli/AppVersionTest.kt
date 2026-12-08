package com.rotalex.videostudio.cli

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class AppVersionTest {

    @Test
    fun `app version comes from the single build-fed source`() {
        assertTrue(AppVersion.VERSION.isNotBlank(), "version was blank")

        val report = DoctorReport(
            workspace = ".",
            accounts = 0,
            accountsConfigured = false,
            checks = emptyMap(),
        )
        assertEquals(AppVersion.VERSION, report.version)
    }
}
