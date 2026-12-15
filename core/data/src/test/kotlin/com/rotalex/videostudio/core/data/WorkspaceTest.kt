package com.rotalex.videostudio.core.data

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals

class WorkspaceTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `detect finds the ancestor holding PLAN dot md`() {
        val root = temp.resolve("repo")
        val nested = root.resolve("a/b/c")
        Files.createDirectories(nested)
        Files.writeString(root.resolve("PLAN.md"), "# plan")

        assertEquals(root, Workspace.detect(nested).root)
    }

    @Test
    fun `detect finds the ancestor holding an accounts directory`() {
        val root = temp.resolve("ws")
        val nested = root.resolve("deep/nested")
        Files.createDirectories(root.resolve("accounts"))
        Files.createDirectories(nested)

        assertEquals(root, Workspace.detect(nested).root)
    }

    @Test
    fun `detect falls back to the start directory when nothing matches`() {
        val nested = temp.resolve("plain/dir")
        Files.createDirectories(nested)

        assertEquals(nested.toAbsolutePath().normalize(), Workspace.detect(nested).root)
    }

    @Test
    fun `detect stops at the nearest matching ancestor`() {
        val outer = temp.resolve("outer")
        val inner = outer.resolve("inner")
        Files.createDirectories(outer.resolve("accounts"))
        Files.createDirectories(inner)
        Files.writeString(outer.resolve("PLAN.md"), "# plan")
        Files.createDirectories(inner.resolve("accounts"))

        assertEquals(inner, Workspace.detect(inner).root)
    }

    @Test
    fun `derived paths resolve inside the root`() {
        val workspace = Workspace(temp)

        assertEquals(temp.resolve("accounts"), workspace.accountsDir)
        assertEquals(temp.resolve("video-studio.json"), workspace.configFile)
    }

    @Test
    fun `detect ignores a PLAN dot md directory`() {
        val root = temp.resolve("repo")
        val nested = root.resolve("a/b")
        Files.createDirectories(root.resolve("PLAN.md"))
        Files.createDirectories(nested)

        assertEquals(nested.toAbsolutePath().normalize(), Workspace.detect(nested).root)
    }

    @Test
    fun `detect ignores an accounts regular file`() {
        val outer = temp.resolve("outer")
        Files.createDirectories(outer)
        Files.writeString(outer.resolve("accounts"), "not a dir")
        Files.createDirectories(outer.resolve("real").resolve("accounts"))

        assertEquals(outer.resolve("real"), Workspace.detect(outer.resolve("real")).root)
    }
}
