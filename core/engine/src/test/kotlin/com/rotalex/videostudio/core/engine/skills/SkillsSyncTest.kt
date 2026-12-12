package com.rotalex.videostudio.core.engine.skills

import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class SkillsSyncTest {

    @TempDir
    lateinit var root: Path

    private val sync = SkillsSync()

    private fun writeZip(path: Path, entries: Map<String, String>, prefix: String? = null) {
        path.parent?.let { Files.createDirectories(it) }
        ZipOutputStream(Files.newOutputStream(path)).use { zip ->
            for ((relative, content) in entries) {
                val name = if (prefix == null) relative else "$prefix/$relative"
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
    }

    private fun writeDir(dir: Path, files: Map<String, String>) {
        for ((relative, content) in files) {
            val file = dir.resolve(relative)
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, content)
        }
    }

    @Test
    fun `zipTree rejects an entry over the size cap`() {
        val zipPath = root.resolve("download/huge.zip")
        Files.createDirectories(zipPath.parent)
        ZipOutputStream(Files.newOutputStream(zipPath)).use { zip ->
            zip.putNextEntry(ZipEntry("demo/huge.bin"))
            val chunk = ByteArray(1024 * 1024)
            var remaining = SkillsSync.MAX_ZIP_ENTRY_BYTES + 1
            while (remaining > 0) {
                val count = minOf(remaining, chunk.size.toLong()).toInt()
                zip.write(chunk, 0, count)
                remaining -= count
            }
            zip.closeEntry()
        }

        val error = assertFailsWith<IllegalArgumentException> {
            sync.zipTree(zipPath, root.resolve("skills"))
        }
        assertTrue(error.message.orEmpty().contains("too large"), "message: ${error.message}")
    }

    @Test
    fun `zipTree rejects a zip with too many entries`() {
        val zipPath = root.resolve("download/many.zip")
        Files.createDirectories(zipPath.parent)
        ZipOutputStream(Files.newOutputStream(zipPath)).use { zip ->
            repeat(SkillsSync.MAX_ZIP_ENTRIES + 1) { index ->
                zip.putNextEntry(ZipEntry("demo/f$index.txt"))
                zip.write("x".toByteArray())
                zip.closeEntry()
            }
        }

        val error = assertFailsWith<IllegalArgumentException> {
            sync.zipTree(zipPath, root.resolve("skills"))
        }
        assertTrue(error.message.orEmpty().contains("too many"), "message: ${error.message}")
    }

    @Test
    fun `compare separates only-in-zip only-in-dir and different by hash`() {
        val skillDir = root.resolve("skills/demo")
        writeDir(
            skillDir,
            mapOf("same.txt" to "same", "changed.txt" to "dir version", "only-dir.txt" to "d"),
        )
        val zipPath = root.resolve("download/demo.zip")
        writeZip(
            zipPath,
            mapOf("same.txt" to "same", "changed.txt" to "zip version", "only-zip.txt" to "z"),
        )

        val diff = sync.compare("demo", zipPath, skillDir)

        assertEquals(listOf("only-zip.txt"), diff.onlyInZip)
        assertEquals(listOf("only-dir.txt"), diff.onlyInDir)
        assertEquals(listOf("changed.txt"), diff.different)
        assertEquals(1, diff.identical)
        assertEquals(false, diff.inSync)
    }

    @Test
    fun `compare strips a single common root segment matching the skill dir`() {
        val skillDir = root.resolve("skills/demo")
        writeDir(skillDir, mapOf("a.txt" to "a"))
        val zipPath = root.resolve("download/demo.zip")
        writeZip(zipPath, mapOf("a.txt" to "a"), prefix = "demo")

        val diff = sync.compare("demo", zipPath, skillDir)
        assertTrue(diff.inSync, diff.toString())
    }

    @Test
    fun `restore rewrites the dir from the zip and removes stale files`() {
        val skillDir = root.resolve("skills/demo")
        writeDir(skillDir, mapOf("stale.txt" to "old", "fic.txt" to "viejo"))
        val zipPath = root.resolve("download/demo.zip")
        writeZip(zipPath, mapOf("fic.txt" to "nuevo", "script.py" to "print(1)\n", "sub/deep.txt" to "deep"))

        val written = sync.restore("demo", zipPath, skillDir)

        assertEquals(3, written)
        assertEquals("nuevo", Files.readString(skillDir.resolve("fic.txt")))
        assertTrue(Files.notExists(skillDir.resolve("stale.txt")))
        assertEquals("deep", Files.readString(skillDir.resolve("sub/deep.txt")))
        assertTrue(sync.compare("demo", zipPath, skillDir).inSync)
    }

    @Test
    fun `buildZip preserves old entry order appends new and fixes timestamps`() {
        val skillDir = root.resolve("skills/demo")
        writeDir(skillDir, mapOf("b.txt" to "b", "a.txt" to "a", "c.txt" to "c"))
        val zipPath = root.resolve("download/demo.zip")
        writeZip(zipPath, mapOf("b.txt" to "old-b", "gone.txt" to "gone", "a.txt" to "old-a"), prefix = "demo")

        val entries = sync.buildZip("demo", skillDir, zipPath)

        assertEquals(3, entries)
        ZipFile(zipPath.toFile()).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertEquals(listOf("demo/b.txt", "demo/a.txt", "demo/c.txt"), names)
            val first = zip.entries().nextElement()
            assertEquals(LocalDateTime.of(2026, 1, 1, 0, 0), first.timeLocal)
        }
    }

    @Test
    fun `paired skills splits zips with and without dirs`() {
        writeDir(root.resolve("skills/demo"), mapOf("a.txt" to "a"))
        writeZip(root.resolve("download/demo.zip"), mapOf("a.txt" to "a"))
        writeZip(root.resolve("download/orphan.zip"), mapOf("a.txt" to "a"))

        val (paired, skipped) = sync.pairedSkills(root)

        assertEquals(listOf("demo"), paired)
        assertEquals(listOf("orphan"), skipped)
    }

    @Test
    fun `bundle applies exclusions puts LEEME first and verifies CRC`() {
        val fabrica = root.resolve("fabrica-guiones")
        writeDir(
            fabrica.resolve("salidas/pkg"),
            mapOf("manifest.json" to "{}", "render.mp4" to "video"),
        )
        writeDir(
            fabrica.resolve("snapshots"),
            mapOf("viejo.zip" to "snap"),
        )
        Files.createDirectories(root.resolve("scripts"))
        Files.writeString(root.resolve("scripts/tool.py"), "print(1)")
        Files.writeString(root.resolve("scripts/tool.pyc"), "bytecode")
        Files.createDirectories(root.resolve("download"))
        Files.writeString(root.resolve("download/LEEME-colab-farm.md"), "leeme")
        Files.writeString(root.resolve("worklog.md"), "log")

        val report = sync.buildBundle(root, LocalDate.of(2026, 12, 12))

        assertEquals("colab-farm-todo-en-uno_2026-12-12.zip", report.file)
        val zipPath = root.resolve("download/colab-farm-todo-en-uno_2026-12-12.zip")
        ZipFile(zipPath.toFile()).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertEquals("LEEME.md", names.first())
            assertTrue("scripts/tool.py" in names, names.toString())
            assertTrue("fabrica-guiones/salidas/pkg/render.mp4" in names, names.toString())
            assertTrue(names.none { it.contains("snapshots") }, names.toString())
            assertTrue(names.none { it.endsWith(".pyc") }, names.toString())
            assertTrue(names.none { it.contains("colab-farm-todo-en-uno") }, names.toString())
        }
        assertEquals(1, report.sections["scripts/"])
        assertEquals(2, report.sections["fabrica-guiones/"])
    }

    @Test
    fun `bundle tolerates a missing LEEME and missing roots`() {
        Files.createDirectories(root.resolve("scripts"))
        Files.writeString(root.resolve("scripts/only.py"), "x")

        val report = sync.buildBundle(root.resolve("nada"), LocalDate.of(2026, 12, 12))

        assertEquals(0, report.entries)
    }
}
