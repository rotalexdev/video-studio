package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.testing.test
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ManualRunPathsTest {
    @TempDir
    lateinit var temp: Path

    private fun manualFile(): Path = temp.resolve("fabrica-guiones/manual/OPERACION.md")

    @Test
    fun `print mode announces the manual and writes nothing`() {
        val result =
            ManualCommand().test(listOf("--legacy", temp.toString()))

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("# manual (T44)"), result.stdout)
        assertTrue(result.stdout.contains("Tools:"), result.stdout)
        assertTrue(result.stdout.contains("(run with --write"), result.stdout)
        assertFalse(Files.exists(manualFile()))
    }

    @Test
    fun `write mode persists the operations manual under the legacy payload`() {
        val result =
            ManualCommand().test(listOf("--legacy", temp.toString(), "--write"))

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("manual: "), result.stdout)
        assertTrue(result.stdout.contains("OPERACION.md"), result.stdout)
        assertTrue(Files.isRegularFile(manualFile()))
        val content = Files.readString(manualFile())
        assertTrue(content.contains("# Operations manual"), content.take(200))
        assertTrue(content.contains("### board"), "missing board section")
    }

    @Test
    fun `json mode emits the structured report`() {
        val result =
            ManualCommand().test(listOf("--legacy", temp.toString(), "--json"))

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("\"summary\""), result.stdout.take(300))
        assertTrue(result.stdout.contains("\"board\""), result.stdout.take(300))
    }

    @Test
    fun `gate mode passes when the inventory has no failures`() {
        val result =
            ManualCommand().test(listOf("--legacy", temp.toString(), "--gate"))

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("GATE manual: OK"), result.stdout)
    }
}
