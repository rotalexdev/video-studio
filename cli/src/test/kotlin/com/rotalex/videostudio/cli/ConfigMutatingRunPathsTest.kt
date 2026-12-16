package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.testing.test
import com.rotalex.videostudio.core.data.ConfigStore
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConfigMutatingRunPathsTest {

    @TempDir
    lateinit var temp: Path

    private fun configFile(): Path = temp.resolve("video-studio.json")

    private fun store(): ConfigStore = ConfigStore(configFile())

    @Test
    fun `set get list and remove round-trip through the commands`() {
        val set =
            ConfigSetCommand(store = ::store).test("tema oscuro")
        assertEquals(0, set.statusCode)
        assertTrue(set.stdout.contains("tema=oscuro"), set.stdout)
        assertTrue(Files.isRegularFile(configFile()))
        assertTrue(Files.readString(configFile()).contains("\"tema\""))

        val overwrite =
            ConfigSetCommand(store = ::store).test("tema claro")
        assertEquals(0, overwrite.statusCode)

        val get =
            ConfigGetCommand(store = ::store).test("tema")
        assertEquals(0, get.statusCode)
        assertTrue(get.stdout.contains("claro"), get.stdout)

        val list =
            ConfigListCommand(store = ::store).test("")
        assertEquals(0, list.statusCode)
        assertTrue(list.stdout.contains("tema=claro"), list.stdout)

        val remove =
            ConfigRemoveCommand(store = ::store).test("tema")
        assertEquals(0, remove.statusCode)
        assertTrue(remove.stdout.contains("removed: tema"), remove.stdout)

        val missing =
            ConfigGetCommand(store = ::store).test("tema")
        assertEquals(5, missing.statusCode)
    }

    @Test
    fun `remove on a missing key exits five without creating the file`() {
        val remove =
            ConfigRemoveCommand(store = ::store).test("fantasma")

        assertEquals(5, remove.statusCode)
        assertTrue(remove.stdout.contains("Configuration key not found: fantasma"), remove.stdout)
        assertFalse(Files.exists(configFile()))
    }

    @Test
    fun `set creates missing parent directories`() {
        val deep = temp.resolve("a/b/c/video-studio.json")
        val deepStore = ConfigStore(deep)

        val set =
            ConfigSetCommand(store = { deepStore }).test("nivel profundo")
        assertEquals(0, set.statusCode)
        assertEquals("profundo", deepStore.get("nivel"))
    }
}
