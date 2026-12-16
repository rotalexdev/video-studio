package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.testing.test
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CliRunPathsTest {
    @Test
    fun `version command prints the single-source version`() {
        val result = VersionCommand().test("")

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("video-studio ${AppVersion.VERSION}"), result.stdout)
    }

    @Test
    fun `root version subcommand prints the version`() {
        val result = videoStudioRoot().test("version")

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("video-studio"), result.stdout)
    }

    @Test
    fun `help for version exits zero and shows usage`() {
        val result = VersionCommand().test("--help")

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("Usage"), result.stdout)
        assertTrue(result.stdout.contains("version"), result.stdout)
    }

    @Test
    fun `unknown root subcommand fails without exiting the process`() {
        val result = videoStudioRoot().test("comando-que-no-existe")

        assertTrue(result.statusCode != 0)
        assertTrue(result.output.isNotBlank())
    }

    @Test
    fun `config get on a missing key exits five`() {
        val result = ConfigGetCommand().test("clave-que-no-existe-xyz")

        assertEquals(5, result.statusCode)
        assertTrue(result.stdout.contains("clave-que-no-existe-xyz"), result.stdout)
    }

    @Test
    fun `config list on an empty store says so`() {
        val result = ConfigListCommand().test("")

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("No configuration values."), result.stdout)
    }
}
