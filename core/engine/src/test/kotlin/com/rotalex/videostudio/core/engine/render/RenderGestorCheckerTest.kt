package com.rotalex.videostudio.core.engine.render

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class RenderGestorCheckerTest {

    @TempDir
    lateinit var root: Path

    private fun shaOf(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun writeScript(name: String, text: String): String {
        val dir = root.resolve("fabrica-guiones/guiones")
        Files.createDirectories(dir)
        Files.writeString(dir.resolve(name), text)
        return shaOf(text)
    }

    private fun writePackage(
        slug: String,
        scriptFile: String,
        scriptSha: String,
        timelineFrames: Int? = null,
        perBeatFrames: Map<String, Int> = emptyMap(),
        mp4: Boolean = true,
        report: String? = null,
    ): Path {
        val pkg = root.resolve("fabrica-guiones/salidas/$slug")
        Files.createDirectories(pkg)
        val timeline = if (timelineFrames == null) "" else """"timeline": {"frames": $timelineFrames},"""
        val perBeat = perBeatFrames.entries.joinToString(",") { (id, frames) ->
            "\"$id\": {\"frames\": $frames}"
        }
        Files.writeString(
            pkg.resolve("manifest.json"),
            """{$timeline"guion": {"file": "$scriptFile", "sha256": "$scriptSha"}, """ +
                """"audio": {"per_beat": {$perBeat}}}""",
        )
        if (mp4) Files.writeString(pkg.resolve("render.mp4"), "mp4")
        if (report != null) Files.writeString(pkg.resolve("render_report.json"), report)
        return pkg
    }

    @Test
    fun `current when qa passes frames match timeline and sha is current`() {
        val sha = writeScript("guion-uno_acc-a.yaml", "guion uno")
        writePackage(
            slug = "pkg-uno",
            scriptFile = "guion-uno_acc-a.yaml",
            scriptSha = sha,
            timelineFrames = 300,
            report = """{"qa": [{"name": "frames", "ok": true}], "frames_rendered": 300, "fps": 30}""",
        )

        val report = RenderGestorChecker().analyze(root)

        val state = report.states.single()
        assertEquals("CURRENT", state.state)
        assertEquals("300 frames @ 30fps", state.detail)
        assertEquals(true, state.scriptCurrent)
        assertEquals(1, report.current)
        assertTrue(report.findings.isEmpty(), report.findings.toString())
    }

    @Test
    fun `kotlin render report shape is also current`() {
        val sha = writeScript("guion-uno_acc-a.yaml", "guion uno")
        writePackage(
            slug = "pkg-uno",
            scriptFile = "guion-uno_acc-a.yaml",
            scriptSha = sha,
            perBeatFrames = mapOf("b1" to 100, "b2" to 200),
            report = """{"items": [{"name": "frames", "ok": true}], "frames": 300, "fps": 30}""",
        )

        val report = RenderGestorChecker().analyze(root)
        assertEquals("CURRENT", report.states.single().state)
    }

    @Test
    fun `frame mismatch and sha mismatch are stale`() {
        val sha = writeScript("guion-uno_acc-a.yaml", "guion uno")
        writePackage(
            slug = "pkg-frames",
            scriptFile = "guion-uno_acc-a.yaml",
            scriptSha = sha,
            timelineFrames = 300,
            report = """{"qa": [{"name": "frames", "ok": true}], "frames_rendered": 250, "fps": 30}""",
        )
        writePackage(
            slug = "pkg-sha",
            scriptFile = "guion-uno_acc-a.yaml",
            scriptSha = "0".repeat(64),
            timelineFrames = 300,
            report = """{"qa": [{"name": "frames", "ok": true}], "frames_rendered": 300, "fps": 30}""",
        )

        val report = RenderGestorChecker().analyze(root)

        assertEquals(2, report.states.count { it.state == "STALE" })
        assertEquals(2, report.findings.count { it.rule == "G2-render-stale" })
        assertTrue(
            report.states.single { it.slug == "pkg-frames" }.detail.contains("250 frames vs timeline 300"),
        )
        assertTrue(
            report.states.single { it.slug == "pkg-sha" }.detail.contains("different sha"),
        )
    }

    @Test
    fun `broken variants fail G1`() {
        val sha = writeScript("guion-uno_acc-a.yaml", "guion uno")
        // mp4 without report
        writePackage("pkg-a", "guion-uno_acc-a.yaml", sha, timelineFrames = 10, report = null)
        // unreadable report
        writePackage("pkg-b", "guion-uno_acc-a.yaml", sha, timelineFrames = 10, report = "{roto")
        // QA failure
        writePackage(
            "pkg-c", "guion-uno_acc-a.yaml", sha, timelineFrames = 10,
            report = """{"qa": [{"name": "audio", "ok": false}, {"name": "frames", "ok": true}], "frames_rendered": 10, "fps": 30}""",
        )
        // report ok but mp4 missing
        writePackage(
            "pkg-d", "guion-uno_acc-a.yaml", sha, timelineFrames = 10, mp4 = false,
            report = """{"qa": [{"name": "frames", "ok": true}], "frames_rendered": 10, "fps": 30}""",
        )

        val report = RenderGestorChecker().analyze(root)

        assertEquals(4, report.states.count { it.state == "BROKEN" })
        assertEquals(4, report.findings.count { it.rule == "G1-render-roto" })
        assertTrue(
            report.states.single { it.slug == "pkg-c" }.detail.contains("audio"),
            report.states.toString(),
        )
    }

    @Test
    fun `missing render warns G3 and pkg filter narrows the scan`() {
        val sha = writeScript("guion-uno_acc-a.yaml", "guion uno")
        writePackage("pkg-a", "guion-uno_acc-a.yaml", sha, mp4 = false, report = null)
        writePackage(
            "pkg-b", "guion-uno_acc-a.yaml", sha, timelineFrames = 5,
            report = """{"qa": [], "frames_rendered": 5, "fps": 30}""",
        )

        val all = RenderGestorChecker().analyze(root)
        assertEquals("NO_RENDER", all.states.single { it.slug == "pkg-a" }.state)
        assertTrue(all.findings.any { it.rule == "G3-sin-render" })

        val only = RenderGestorChecker().analyze(root, onlySlug = "pkg-b")
        assertEquals(1, only.packages)
        assertEquals("CURRENT", only.states.single().state)
    }
}
