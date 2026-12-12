package com.rotalex.videostudio.core.engine.snapshot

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

class SnapshotManagerTest {

    @TempDir
    lateinit var root: Path

    private val manager = SnapshotManager()
    private val date: LocalDate = LocalDate.of(2026, 11, 23)

    private fun writePackage(slug: String = "pkg-a"): Path {
        val pkg = root.resolve("fabrica-guiones/salidas/$slug")
        Files.createDirectories(pkg.resolve("audio"))
        Files.createDirectories(pkg.resolve("publish"))
        Files.writeString(pkg.resolve("manifest.json"), """{"guion": {}}""")
        Files.writeString(pkg.resolve("captions.srt"), "1\n00:00:00,000 --> 00:00:01,000\nHola\n")
        Files.writeString(pkg.resolve("guion-replanado.yaml"), "estilo: story-turn\n")
        Files.writeString(pkg.resolve("not-included.txt"), "fuera")
        Files.writeString(pkg.resolve("render.mp4"), "fake-mp4-bytes")
        Files.writeString(pkg.resolve("audio/beat.wav"), "wav-bytes")
        Files.writeString(pkg.resolve(".DS_Store"), "junk")
        Files.writeString(pkg.resolve("publish/kit.txt"), "kit")
        return pkg
    }

    private fun zipEntryNames(zip: Path): List<String> =
        ZipFile(zip.toFile()).use { it.entries().toList().map { entry -> entry.name } }

    @Test
    fun `create excludes render and unknown files by default and includes them on request`() {
        writePackage()

        val (zip, count) = manager.create(root, "pkg-a", date, withRender = false)
        assertEquals("pkg-a-2026-11-23.zip", zip.fileName.toString())
        val names = zipEntryNames(zip)
        assertEquals(count, names.size)
        assertTrue(names.contains("pkg-a/manifest.json"), names.toString())
        assertTrue(names.contains("pkg-a/audio/beat.wav"), names.toString())
        assertTrue(names.contains("pkg-a/publish/kit.txt"), names.toString())
        assertTrue(names.none { it.endsWith("render.mp4") }, names.toString())
        assertTrue(names.none { it.endsWith("not-included.txt") }, names.toString())
        assertTrue(names.none { it.endsWith(".DS_Store") }, names.toString())

        val (zipWithRender, _) = manager.create(root, "pkg-a", date, withRender = true)
        assertTrue(zipEntryNames(zipWithRender).any { it.endsWith("render.mp4") })
    }

    @Test
    fun `created zips are byte reproducible with the fixed legacy timestamp`() {
        writePackage()

        val (first, _) = manager.create(root, "pkg-a", date, withRender = false)
        val firstBytes = Files.readAllBytes(first)
        val (second, _) = manager.create(root, "pkg-a", date, withRender = false)
        val secondBytes = Files.readAllBytes(second)

        assertTrue(firstBytes.contentEquals(secondBytes))
        ZipFile(second.toFile()).use { zip ->
            val entry = zip.entries().nextElement()
            assertEquals(LocalDateTime.of(1980, 1, 1, 0, 0), entry.timeLocal)
        }
    }

    @Test
    fun `restore round trips the package and honors the destination slug`() {
        val pkg = writePackage()
        val (zip, _) = manager.create(root, "pkg-a", date, withRender = false)
        Files.delete(pkg.resolve("audio/beat.wav"))
        Files.delete(pkg.resolve("captions.srt"))

        val (restoredDir, files) = manager.restore(root, zip)
        assertEquals("pkg-a", restoredDir.fileName.toString())
        assertTrue(files > 0)
        assertEquals("wav-bytes", Files.readString(restoredDir.resolve("audio/beat.wav")))
        assertTrue(Files.isRegularFile(restoredDir.resolve("captions.srt")))

        val (otherDir, _) = manager.restore(root, zip, destinationSlug = "pkg-copia")
        assertEquals("pkg-copia", otherDir.fileName.toString())
        assertTrue(Files.isRegularFile(otherDir.resolve("manifest.json")))
    }

    @Test
    fun `restore refuses entries that escape the package directory`() {
        val snapshots = root.resolve("fabrica-guiones/snapshots")
        Files.createDirectories(snapshots)
        val evil = snapshots.resolve("pkg-a-2026-11-23.zip")
        ZipOutputStream(Files.newOutputStream(evil)).use { zip ->
            val manifest = ZipEntry("pkg-a/manifest.json")
            zip.putNextEntry(manifest)
            zip.write("{}".toByteArray())
            zip.closeEntry()
            val escape = ZipEntry("pkg-a/../../evil.txt")
            zip.putNextEntry(escape)
            zip.write("evil".toByteArray())
            zip.closeEntry()
        }

        assertFailsWith<SnapshotException> {
            manager.restore(root, evil)
        }
        assertTrue(Files.notExists(root.resolve("fabrica-guiones/evil.txt")))
    }

    @Test
    fun `verify distinguishes healthy, manifest-less and unreadable zips`() {
        writePackage()
        val (zip, _) = manager.create(root, "pkg-a", date, withRender = false)
        val (ok, _) = manager.verify(zip)
        assertTrue(ok)

        val snapshots = manager.snapshotsDir(root)
        val noManifest = snapshots.resolve("vacio-2026-11-23.zip")
        ZipOutputStream(Files.newOutputStream(noManifest)).use { zipOut ->
            zipOut.putNextEntry(ZipEntry("vacio/readme.txt"))
            zipOut.write("hola".toByteArray())
            zipOut.closeEntry()
        }
        val (okNoManifest, detail) = manager.verify(noManifest)
        assertEquals(false, okNoManifest)
        assertTrue(detail.contains("manifest"), detail)

        val garbage = snapshots.resolve("basura-2026-11-23.zip")
        Files.writeString(garbage, "esto no es un zip")
        val (okGarbage, _) = manager.verify(garbage)
        assertEquals(false, okGarbage)
    }

    @Test
    fun `purge keeps the newest N per slug and nothing when N covers all`() {
        val snapshots = manager.snapshotsDir(root)
        Files.createDirectories(snapshots)
        for (day in listOf("01", "02", "03")) {
            Files.writeString(snapshots.resolve("pkg-a-2026-11-$day.zip"), "x")
        }
        for (day in listOf("01", "02")) {
            Files.writeString(snapshots.resolve("pkg-b-2026-11-$day.zip"), "x")
        }

        val deleted = manager.purge(root, keep = 2)

        assertEquals(listOf("pkg-a-2026-11-01.zip"), deleted.map { it.fileName.toString() })
        assertTrue(Files.notExists(snapshots.resolve("pkg-a-2026-11-01.zip")))
        assertTrue(Files.isRegularFile(snapshots.resolve("pkg-b-2026-11-01.zip")))

        val noneDeleted = manager.purge(root, keep = 5)
        assertTrue(noneDeleted.isEmpty())
    }

    @Test
    fun `verify rejects an entry over the size cap and restore refuses it`() {
        val snapshots = manager.snapshotsDir(root)
        Files.createDirectories(snapshots)
        val evil = snapshots.resolve("pkg-a-2026-11-23.zip")
        ZipOutputStream(Files.newOutputStream(evil)).use { zip ->
            zip.putNextEntry(ZipEntry("pkg-a/manifest.json"))
            zip.write("{}".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("pkg-a/huge.bin"))
            val chunk = ByteArray(1024 * 1024)
            var remaining = SnapshotManager.MAX_ZIP_ENTRY_BYTES + 1
            while (remaining > 0) {
                val count = minOf(remaining, chunk.size.toLong()).toInt()
                zip.write(chunk, 0, count)
                remaining -= count
            }
            zip.closeEntry()
        }

        val (ok, detail) = manager.verify(evil)
        assertEquals(false, ok)
        assertTrue(detail.contains("too large"), detail)
        assertFailsWith<SnapshotException> { manager.restore(root, evil) }
        assertTrue(Files.notExists(root.resolve("fabrica-guiones/salidas/pkg-a/huge.bin")))
    }

    @Test
    fun `verify rejects a zip with too many entries`() {
        val snapshots = manager.snapshotsDir(root)
        Files.createDirectories(snapshots)
        val evil = snapshots.resolve("pkg-a-2026-11-23.zip")
        ZipOutputStream(Files.newOutputStream(evil)).use { zip ->
            zip.putNextEntry(ZipEntry("pkg-a/manifest.json"))
            zip.write("{}".toByteArray())
            zip.closeEntry()
            repeat(SnapshotManager.MAX_ZIP_ENTRIES) { index ->
                zip.putNextEntry(ZipEntry("pkg-a/f$index.txt"))
                zip.write("x".toByteArray())
                zip.closeEntry()
            }
        }

        val (ok, detail) = manager.verify(evil)
        assertEquals(false, ok)
        assertTrue(detail.contains("too many"), detail)
        assertFailsWith<SnapshotException> { manager.restore(root, evil) }
    }

    @Test
    fun `slug of zip strips the three-part date`() {
        assertEquals("pkg-a", SnapshotManager.slugOfZip("pkg-a-2026-11-23.zip"))
        assertEquals("myth-tear-feroz", SnapshotManager.slugOfZip("myth-tear-feroz-2026-01-01.zip"))
        assertEquals("sinfecha", SnapshotManager.slugOfZip("sinfecha.zip"))
    }

    @Test
    fun `gate reports S0 without dir, S1 without snapshot and S2 for broken zips`() {
        writePackage()
        val noDir = manager.gate(root)
        assertEquals(
            listOf("S1-sin-snapshot", "S0-sin-dir"),
            noDir.findings.map { it.rule },
        )

        Files.createDirectories(manager.snapshotsDir(root))
        Files.writeString(manager.snapshotsDir(root).resolve("pkg-a-2026-11-23.zip"), "roto")
        val broken = manager.gate(root)
        assertEquals(listOf("S2-roto"), broken.findings.map { it.rule })
        assertEquals("FAIL", broken.findings.single().severity)
        assertEquals(1, broken.packages)
        assertEquals(1, broken.snapshots)

        manager.create(root, "pkg-a", date, withRender = false)
        // The broken zip still exists under the same name? No: create
        // replaced it, so the gate is clean now.
        val clean = manager.gate(root)
        assertTrue(clean.findings.isEmpty(), clean.findings.toString())
    }

    @Test
    fun `create refuses a directory without manifest`() {
        val dir = root.resolve("fabrica-guiones/salidas/no-pkg")
        Files.createDirectories(dir)
        assertFailsWith<SnapshotException> {
            manager.create(root, "no-pkg", date, withRender = false)
        }
    }
}
