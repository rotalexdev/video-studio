package com.rotalex.videostudio.core.engine.calendar

import com.rotalex.videostudio.core.domain.CalendarAccountInput
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class CalendarPlannerTest {

    @TempDir
    lateinit var root: Path

    private fun shaOf(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun fabrica(): Path {
        val dir = root.resolve("fabrica-guiones")
        Files.createDirectories(dir.resolve("guiones"))
        Files.createDirectories(dir.resolve("salidas"))
        return dir
    }

    private fun writeScript(name: String, text: String): String {
        Files.writeString(fabrica().resolve("guiones").resolve(name), text)
        return shaOf(text)
    }

    private fun writeManifest(
        folder: String,
        sha: String,
        account: String,
        durationS: Double? = null,
        kitReady: Boolean = false,
    ) {
        val pkg = fabrica().resolve("salidas").resolve(folder)
        Files.createDirectories(pkg)
        val timeline = if (durationS == null) "" else """"timeline": {"duracion_s": $durationS},"""
        Files.writeString(
            pkg.resolve("manifest.json"),
            """{$timeline"guion": {"file": "guion-x.yaml", "sha256": "$sha", "cuenta": "$account"}}""",
        )
        if (kitReady) {
            val publish = pkg.resolve("publish")
            Files.createDirectories(publish)
            Files.writeString(publish.resolve("kit.txt"), "kit")
        }
    }

    private fun accounts() = listOf(
        CalendarAccountInput(account = "acc-a", schedule = "18:00"),
        CalendarAccountInput(account = "acc-b", schedule = "23:30"),
    )

    @Test
    fun `ready scripts land on consecutive days with staggered platform times`() {
        val shaA = writeScript("guion-uno_acc-a.yaml", "uno")
        val shaB = writeScript("guion-dos_acc-a.yaml", "dos")
        val shaC = writeScript("guion-tres_acc-b.yaml", "tres")
        writeManifest("pkg-uno", shaA, "acc-a", durationS = 42.0, kitReady = true)
        writeManifest("pkg-dos", shaB, "acc-a")
        writeManifest("pkg-tres", shaC, "acc-b", durationS = 30.0)

        val report = CalendarPlanner().build(
            payloadRoot = root,
            from = LocalDate.of(2026, 11, 23),
            accounts = accounts(),
            scripts = listOf(
                CalendarScriptInput(slug = "uno-acc-a", account = "acc-a", topic = "tema uno", sha256 = shaA),
                CalendarScriptInput(slug = "dos-acc-a", account = "acc-a", sha256 = shaB),
                CalendarScriptInput(slug = "tres-acc-b", account = "acc-b", sha256 = shaC),
            ),
        )

        assertEquals(3, report.entries.size)
        assertTrue(report.findings.isEmpty(), report.findings.toString())
        // Within an account videos fill slug-sorted (dos before uno);
        // the plan itself is sorted by (date, account).
        assertEquals("dos-acc-a", report.entries[0].slug)
        assertEquals("2026-11-23", report.entries[0].date)
        assertEquals("18:30", report.entries[0].schedules["reels"])
        assertEquals(false, report.entries[0].kitReady)
        assertEquals(null, report.entries[0].durationS)
        assertEquals("tres-acc-b", report.entries[1].slug)
        assertEquals("2026-11-23", report.entries[1].date)
        assertEquals("23:30", report.entries[1].schedules["tiktok"])
        assertEquals("00:30", report.entries[1].schedules["shorts"])
        assertEquals("uno-acc-a", report.entries[2].slug)
        assertEquals("2026-11-24", report.entries[2].date)
        assertEquals("18:00", report.entries[2].schedules["tiktok"])
        assertEquals("19:00", report.entries[2].schedules["shorts"])
        assertEquals(42.0, report.entries[2].durationS)
        assertEquals("tema uno", report.entries[2].topic)
        assertTrue(report.entries[2].kitReady)
    }

    @Test
    fun `build is deterministic for the same inputs`() {
        val sha = writeScript("guion-uno_acc-a.yaml", "uno")
        writeManifest("pkg-uno", sha, "acc-a")
        val scripts = listOf(
            CalendarScriptInput(slug = "uno-acc-a", account = "acc-a", sha256 = sha),
        )

        val first = CalendarPlanner().build(root, LocalDate.of(2026, 11, 23), accounts(), scripts)
        val second = CalendarPlanner().build(root, LocalDate.of(2026, 11, 23), accounts(), scripts)

        assertEquals(first, second)
    }

    @Test
    fun `published slugs are excluded unless todos is set`() {
        val sha = writeScript("guion-uno_acc-a.yaml", "uno")
        writeManifest("pkg-uno", sha, "acc-a")
        val metricas = fabrica().resolve("metricas")
        Files.createDirectories(metricas)
        Files.writeString(
            metricas.resolve("metricas.csv"),
            "fecha,slug,vistas\n# comentario\n2026-11-01,uno-acc-a,100\n",
        )
        val scripts = listOf(
            CalendarScriptInput(slug = "uno-acc-a", account = "acc-a", sha256 = sha),
        )

        val excluded = CalendarPlanner().build(
            payloadRoot = root,
            from = LocalDate.of(2026, 11, 23),
            accounts = accounts(),
            scripts = scripts,
        )
        assertTrue(excluded.entries.isEmpty())

        val included = CalendarPlanner().build(
            payloadRoot = root,
            from = LocalDate.of(2026, 11, 23),
            accounts = accounts(),
            scripts = scripts,
            includePublished = true,
        )
        assertEquals(1, included.entries.size)
    }

    @Test
    fun `account without schedule fails C1 per ready video and unregistered warns C4`() {
        val shaA = writeScript("guion-uno_acc-x.yaml", "uno")
        val shaB = writeScript("guion-dos_ghost.yaml", "dos")
        val shaStale = writeScript("guion-tres_acc-a.yaml", "tres")
        writeManifest("pkg-uno", shaA, "acc-x")
        writeManifest("pkg-dos", shaB, "ghost")
        writeManifest("pkg-stale", "0".repeat(64), "acc-a")

        val report = CalendarPlanner().build(
            payloadRoot = root,
            from = LocalDate.of(2026, 11, 23),
            accounts = listOf(CalendarAccountInput(account = "acc-x", schedule = "")),
            scripts = listOf(
                CalendarScriptInput(slug = "uno-acc-x", account = "acc-x", sha256 = shaA),
                CalendarScriptInput(slug = "dos-ghost", account = "ghost", sha256 = shaB),
                CalendarScriptInput(slug = "tres-acc-a", account = "acc-a", sha256 = shaStale),
            ),
        )

        assertTrue(report.entries.isEmpty())
        assertEquals(
            listOf("C4-cuenta-registrada", "C1-horario"),
            report.findings.map { it.rule },
        )
        assertEquals("AVISO", report.findings[0].severity)
        assertEquals("FAIL", report.findings[1].severity)
        assertTrue(report.findings[1].detail.contains("ready videos: 1"), report.findings[1].detail)
    }

    @Test
    fun `series episode labels come from the legacy series files`() {
        val sha = writeScript("guion-uno_acc-a.yaml", "uno")
        writeManifest("pkg-uno", sha, "acc-a")
        val seriesDir = fabrica().resolve("series")
        Files.createDirectories(seriesDir)
        Files.writeString(
            seriesDir.resolve("serie-a.yml"),
            """
            nombre: Rutina diaria
            episodios:
              - n: 2
                guion_slug: uno-acc-a
            """.trimIndent(),
        )

        val report = CalendarPlanner().build(
            payloadRoot = root,
            from = LocalDate.of(2026, 11, 23),
            accounts = accounts(),
            scripts = listOf(
                CalendarScriptInput(slug = "uno-acc-a", account = "acc-a", sha256 = sha),
            ),
        )

        assertEquals("EP2 of Rutina diaria", report.entries.single().series)
    }

    @Test
    fun `next monday is strictly after the given day`() {
        // 2026-11-23 is a Monday.
        assertEquals(LocalDate.of(2026, 11, 30), CalendarPlanner.nextMonday(LocalDate.of(2026, 11, 23)))
        assertEquals(LocalDate.of(2026, 11, 30), CalendarPlanner.nextMonday(LocalDate.of(2026, 11, 24)))
        assertEquals(LocalDate.of(2026, 11, 30), CalendarPlanner.nextMonday(LocalDate.of(2026, 11, 29)))
    }

    @Test
    fun `hhmm plus wraps around midnight`() {
        assertEquals("00:30", CalendarPlanner.hhmmPlus("23:30", 60))
        assertEquals("18:00", CalendarPlanner.hhmmPlus("18:00", 0))
        assertEquals("19:30", CalendarPlanner.hhmmPlus("18:45", 45))
        assertEquals(false, CalendarPlanner.isValidTime("25:00"))
        assertEquals(false, CalendarPlanner.isValidTime("1800"))
        assertEquals(true, CalendarPlanner.isValidTime("7:05"))
    }

    @Test
    fun `legacy accounts parse ids and schedules in file order`() {
        Files.writeString(
            fabrica().resolve("cuentas.yml"),
            """
            cuentas:
              - id: acc-b
                seed: s2
              - id: acc-a
                seed: s1
            publicacion_por_cuenta:
              acc-a:
                horario: "08:15"
            """.trimIndent(),
        )

        val accounts = CalendarPlanner.legacyAccounts(root)

        assertEquals(
            listOf(
                CalendarAccountInput(account = "acc-b", schedule = ""),
                CalendarAccountInput(account = "acc-a", schedule = "08:15"),
            ),
            accounts,
        )
        assertEquals(null, CalendarPlanner.legacyAccounts(root.resolve("missing")))
    }
}
