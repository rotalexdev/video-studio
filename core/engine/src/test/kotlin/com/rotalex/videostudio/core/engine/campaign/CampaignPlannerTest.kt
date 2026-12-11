package com.rotalex.videostudio.core.engine.campaign

import com.rotalex.videostudio.core.domain.CalendarEntry
import com.rotalex.videostudio.core.engine.series.SeriesEpisodeInput
import com.rotalex.videostudio.core.engine.series.SeriesInput
import java.nio.file.Files
import java.nio.file.Path
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class CampaignPlannerTest {

    @TempDir
    lateinit var root: Path

    private val planner = CampaignPlanner()
    private val week: LocalDate = LocalDate.of(2026, 11, 23) // Monday

    private fun entry(
        date: String,
        account: String,
        slug: String,
        topic: String = "tema",
    ) = CalendarEntry(
        date = date,
        account = account,
        slug = slug,
        topic = topic,
        schedules = mapOf("tiktok" to "18:00", "reels" to "18:30", "shorts" to "19:00"),
    )

    private fun series() = listOf(
        SeriesInput(
            file = "acc-a.yml",
            account = "acc-a",
            name = "Rutina diaria",
            episodes = listOf(
                SeriesEpisodeInput(n = 1, topic = "tema uno", slug = "uno-acc-a"),
                SeriesEpisodeInput(n = 2, topic = "tema dos", slug = "dos-acc-a"),
                SeriesEpisodeInput(n = 3, topic = "tema tres", slug = "tres-acc-a"),
            ),
        ),
    )

    private fun scripts() = setOf("uno-acc-a", "dos-acc-a", "tres-acc-a", "suelto-acc-b")

    @Test
    fun `week campaign joins calendar slots with series episodes and bio cta`() {
        val report = planner.build(
            week = week,
            planEntries = listOf(
                entry("2026-11-23", "acc-a", "uno-acc-a", "tema uno"),
                entry("2026-11-24", "acc-a", "dos-acc-a", "tema dos"),
                entry("2026-11-25", "acc-a", "tres-acc-a", "tema tres"),
                entry("2026-11-30", "acc-a", "uno-acc-a", "fuera de semana"),
                entry("2026-11-23", "acc-b", "suelto-acc-b"),
            ),
            bios = mapOf("acc-a" to "Oferta A", "acc-b" to "Oferta B", "acc-c" to "Oferta C"),
            series = series(),
            scriptSlugs = scripts(),
        )

        assertEquals(3, report.campaigns.size)
        val a = report.campaigns.single { it.account == "acc-a" }
        assertEquals("Oferta A", a.fixedCta)
        assertEquals(3, a.slots)
        assertEquals("Rutina diaria; Rutina diaria; Rutina diaria", a.weeklyTopic)
        assertEquals(listOf(1, 2, 3), a.episodes.map { it.ep })
        assertEquals("Rutina diaria", a.episodes[0].series)

        val b = report.campaigns.single { it.account == "acc-b" }
        assertEquals("(loose script)", b.episodes.single().series)
        assertEquals(null, b.episodes.single().ep)
        assertEquals("(mixed)", b.weeklyTopic)

        val c = report.campaigns.single { it.account == "acc-c" }
        assertEquals(0, c.slots)
        assertEquals("no planned content", c.note)

        assertEquals(
            listOf("C6-campana-corta", "C4-cuenta-sin-slots"),
            report.findings.map { it.rule },
        )
    }

    @Test
    fun `broken slot slug fails C5`() {
        val report = planner.build(
            week = week,
            planEntries = listOf(entry("2026-11-23", "acc-a", "fantasma-acc-a")),
            bios = mapOf("acc-a" to "Oferta A"),
            series = series(),
            scriptSlugs = scripts(),
        )

        val c5 = report.findings.single { it.rule == "C5-slot-roto" }
        assertEquals("FAIL", c5.severity)
        assertTrue(c5.detail.contains("fantasma-acc-a"), c5.detail)
    }

    @Test
    fun `anchor re-anchors non-mondays with C2 and keeps mondays clean`() {
        val (monday, findings) = planner.anchorWeek(LocalDate.of(2026, 11, 25))
        assertEquals(LocalDate.of(2026, 11, 23), monday)
        assertEquals(listOf("C2-reanclada"), findings.map { it.rule })
        assertTrue(findings.single().detail.contains("2026-11-23"), findings.single().detail)

        val (clean, cleanFindings) = planner.anchorWeek(LocalDate.of(2026, 11, 23))
        assertEquals(LocalDate.of(2026, 11, 23), clean)
        assertTrue(cleanFindings.isEmpty())

        val (defaulted, defaultFindings) = planner.anchorWeek(null)
        assertEquals(DayOfWeek.MONDAY, defaulted.dayOfWeek)
        assertTrue(defaultFindings.isEmpty())
    }

    @Test
    fun `render week prints campaigns checklist and empty accounts`() {
        val report = planner.build(
            week = week,
            planEntries = listOf(entry("2026-11-23", "acc-a", "uno-acc-a", "tema uno")),
            bios = mapOf("acc-a" to "Oferta A"),
            series = series(),
            scriptSlugs = scripts(),
        )

        val text = planner.renderWeek(report)

        assertTrue(text.contains("# Campaigns of the week of 2026-11-23 (to 2026-11-29)"), text)
        assertTrue(text.contains("## acc-a"), text)
        assertTrue(text.contains("\"Oferta A\""), text)
        assertTrue(text.contains("EP1 \"tema uno\" (Rutina diaria)"), text)
        assertTrue(text.contains("tiktok 18:00"), text)
        assertTrue(text.contains("- [ ] publish:"), text)
        assertTrue(text.contains("- [ ] first-hour:"), text)
        assertTrue(text.contains("- [ ] closing:"), text)
    }

    @Test
    fun `legacy bios parse offers from cuentas yml`() {
        val fabrica = root.resolve("fabrica-guiones")
        Files.createDirectories(fabrica)
        Files.writeString(
            fabrica.resolve("cuentas.yml"),
            """
            cuentas:
              - id: acc-a
            bio_por_cuenta:
              acc-a: { oferta: "Curso completo" }
              acc-b: { oferta: "Ebook gratis" }
            """.trimIndent(),
        )

        val bios = planner.readLegacyBios(root)

        assertEquals(mapOf("acc-a" to "Curso completo", "acc-b" to "Ebook gratis"), bios)
        assertEquals(null, planner.readLegacyBios(root.resolve("missing")))
    }
}
