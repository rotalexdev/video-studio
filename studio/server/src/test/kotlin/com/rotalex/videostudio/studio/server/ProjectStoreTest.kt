package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.core.domain.StudioProjectDraft
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ProjectStoreTest {

    @TempDir
    lateinit var temp: Path

    private fun draft(name: String = "Demo") = StudioProjectDraft(
        name = name,
        account = "mentalidad_feroz",
        cues = listOf(
            SceneCue(
                beatId = "hook",
                onScreen = "text/impact-open",
                onText = "HOLA",
                startFrame = 0,
                endFrame = 89,
            ),
        ),
    )

    @Test
    fun `create persists and reads back across instances`() {
        val store = ProjectStore(temp.resolve("projects"))
        val created = store.create(draft())

        assertEquals("demo", created.id)
        assertTrue(Files.isRegularFile(temp.resolve("projects").resolve("demo.json")))

        val reopened = ProjectStore(temp.resolve("projects"))
        assertEquals(created, reopened.get("demo"))
        assertEquals(listOf(created), reopened.list())
    }

    @Test
    fun `slug collisions get numeric suffixes`() {
        val store = ProjectStore(temp.resolve("projects"))
        val first = store.create(draft("Mi Proyecto!"))
        val second = store.create(draft("Mi Proyecto!"))
        val third = store.create(draft("mi proyecto"))

        assertEquals(listOf("mi-proyecto", "mi-proyecto-2", "mi-proyecto-3"),
            listOf(first.id, second.id, third.id))
        assertEquals(3, store.list().size)
    }

    @Test
    fun `save overwrites and delete removes`() {
        val store = ProjectStore(temp.resolve("projects"))
        val created = store.create(draft())

        val saved = store.save(created.copy(name = "Renombrado"))
        assertEquals("Renombrado", store.get("demo")?.name)
        assertEquals(saved.id, store.get("demo")?.id)

        assertTrue(store.delete("demo"))
        assertNull(store.get("demo"))
        assertTrue(!store.delete("demo"))
    }

    @Test
    fun `invalid ids are rejected`() {
        val store = ProjectStore(temp.resolve("projects"))

        assertFailsWith<IllegalArgumentException> { store.get("../secret") }
        assertFailsWith<IllegalArgumentException> { store.delete("a/b") }
        assertFailsWith<IllegalArgumentException> {
            store.save(StudioProject(id = "Bad Id", name = "X", account = "a"))
        }
        assertFailsWith<IllegalArgumentException> {
            store.create(StudioProjectDraft(name = "   ", account = "a"))
        }
    }

    @Test
    fun `malformed project file surfaces instead of being skipped`() {
        val dir = temp.resolve("projects")
        Files.createDirectories(dir)
        Files.writeString(dir.resolve("broken.json"), "{not json")
        val store = ProjectStore(dir)

        assertFailsWith<IllegalStateException> { store.list() }
    }
}
