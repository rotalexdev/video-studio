package com.rotalex.videostudio.core.data

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir


class ConfigStoreTest {

    @TempDir
    lateinit var temp: Path

    private fun store(): ConfigStore = ConfigStore(temp.resolve("config/video-studio.json"))

    @Test
    fun `missing file reads as empty`() {
        assertEquals(emptyMap(), store().list())
        assertNull(store().get("anything"))
    }

    @Test
    fun `set creates parent dirs and round-trips`() {
        val config = store()

        config.set("theme", "dark")
        config.set("port", "8080")

        assertEquals("dark", config.get("theme"))
        assertEquals("8080", config.get("port"))
        assertEquals(mapOf("theme" to "dark", "port" to "8080"), config.list())
        assertEquals("dark", store().get("theme"))
    }

    @Test
    fun `set overwrites an existing key`() {
        val config = store()
        config.set("theme", "light")
        config.set("theme", "dark")

        assertEquals("dark", config.get("theme"))
        assertEquals(1, config.list().size)
    }

    @Test
    fun `remove deletes only present keys`() {
        val config = store()
        config.set("a", "1")
        config.set("b", "2")

        config.remove("a")
        config.remove("missing")

        assertEquals(mapOf("b" to "2"), config.list())
    }

    @Test
    fun `corrupt file reads as empty instead of throwing`() {
        val file = temp.resolve("config/video-studio.json")
        Files.createDirectories(file.parent)
        Files.writeString(file, "this is not json")

        assertEquals(emptyMap(), ConfigStore(file).list())
    }
}
