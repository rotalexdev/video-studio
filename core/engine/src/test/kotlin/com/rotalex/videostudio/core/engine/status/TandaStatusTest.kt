package com.rotalex.videostudio.core.engine.status

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class TandaStatusTest {
    @TempDir
    lateinit var temp: Path

    private val checker = TandaStatusChecker()

    @Test
    fun `direct slug match without timeline reports plain sha match`() {
        val dir = payload()
        val sha = writeScript(dir, "guion-alpha-demo.yaml")
        writeManifest(dir, folder = "alpha-demo", sha = sha)

        val report = checker.check(dir)

        assertEquals(1, report.upToDate.size)
        assertEquals("alpha-demo", report.upToDate.single().slug)
        assertEquals("sha match", report.upToDate.single().detail)
        assertTrue(report.pending.isEmpty())
        assertTrue(report.warnings.isEmpty())
    }

    @Test
    fun `stale manifest sha is pending and orphaned`() {
        val dir = payload()
        writeScript(dir, "guion-alpha-demo.yaml")
        writeManifest(dir, folder = "alpha-demo", sha = "deadbeefdeadbeef")

        val report = checker.check(dir)

        assertTrue(report.upToDate.isEmpty())
        val pending = report.pending.single()
        assertTrue(pending.detail.startsWith("stale sha script="), pending.detail)
        assertTrue(pending.detail.contains("manifest=deadbeef"), pending.detail)
        assertEquals(1, report.warnings.size)
        assertTrue(report.warnings.single().contains("deadbeef"), "${report.warnings}")
    }

    @Test
    fun `missing package is pending without warnings`() {
        val dir = payload()
        writeScript(dir, "guion-alpha-demo.yaml")

        val report = checker.check(dir)

        assertEquals("no package", report.pending.single().detail)
        assertTrue(report.warnings.isEmpty())
    }

    @Test
    fun `unreadable manifest at the slug folder counts as stale`() {
        val dir = payload()
        writeScript(dir, "guion-alpha-demo.yaml")
        val pkg = Files.createDirectories(dir.resolve("salidas").resolve("alpha-demo"))
        Files.writeString(pkg.resolve("manifest.json"), "{nope")

        val report = checker.check(dir)

        val pending = report.pending.single()
        assertTrue(pending.detail.startsWith("stale sha"), pending.detail)
        assertTrue(pending.detail.endsWith("manifest="), pending.detail)
        assertTrue(report.warnings.isEmpty())
    }

    @Test
    fun `the recovered payload shape is all up to date`() {
        val dir = payload()
        val scriptsDir = Path.of(assertNotNull(javaClass.getResource("/scripts")).toURI())
        val files = Files.list(scriptsDir).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".yaml") }.sorted().toList()
        }
        assertEquals(6, files.size)

        val folders = mapOf(
            "guion-concept-drop-riqueza_mental.yaml" to "concept-drop",
            "guion-method-steps-estoico_diario.yaml" to "method-steps",
            "guion-myth-tear-mentalidad_feroz.yaml" to "myth-tear",
            "guion-objection-chat-riqueza_mental.yaml" to "objection-chat",
            "guion-stat-rush-mentalidad_feroz.yaml" to "stat-rush-feroz",
            "guion-story-turn-estoico_diario.yaml" to "story-turn",
        )
        for (file in files) {
            Files.copy(file, dir.resolve("guiones").resolve(file.fileName.toString()))
            val folder = folders.getValue(file.fileName.toString())
            val timeline = if (folder == "stat-rush-feroz") {
                ""","timeline":{"fps":30,"duracion_s":34.333333333333336,"frames":1030}"""
            } else {
                ""
            }
            val pkg = Files.createDirectories(dir.resolve("salidas").resolve(folder))
            Files.writeString(
                pkg.resolve("manifest.json"),
                """{"guion":{"file":"${file.fileName}","sha256":"${sha256(file)}"}$timeline}""",
            )
        }

        val report = checker.check(dir)

        assertEquals(6, report.upToDate.size, "${report.upToDate} ${report.pending}")
        assertTrue(report.pending.isEmpty())
        assertTrue(report.warnings.isEmpty(), "${report.warnings}")
        val statRush = report.upToDate.single { it.file.contains("stat-rush") }
        assertEquals("stat-rush-feroz", statRush.slug)
        assertEquals("sha match, dur=34.3s frames=1030 @30fps", statRush.detail)
        val concept = report.upToDate.single { it.file.contains("concept-drop") }
        assertEquals("concept-drop", concept.slug)
        assertEquals("sha match (historical slug)", concept.detail)
    }

    private fun payload(): Path {
        val dir = temp.resolve("payload-${System.nanoTime()}")
        Files.createDirectories(dir.resolve("guiones"))
        Files.createDirectories(dir.resolve("salidas"))
        return dir
    }

    private fun writeScript(dir: Path, name: String, content: String = "estilo: concept-drop\n"): String {
        val path = dir.resolve("guiones").resolve(name)
        Files.writeString(path, content)
        return sha256(path)
    }

    private fun writeManifest(dir: Path, folder: String, sha: String) {
        val pkg = Files.createDirectories(dir.resolve("salidas").resolve(folder))
        Files.writeString(pkg.resolve("manifest.json"), """{"guion":{"sha256":"$sha"}}""")
    }

    private fun sha256(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
