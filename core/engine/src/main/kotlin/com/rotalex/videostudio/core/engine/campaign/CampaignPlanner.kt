package com.rotalex.videostudio.core.engine.campaign

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.CalendarEntry
import com.rotalex.videostudio.core.domain.Campaign
import com.rotalex.videostudio.core.domain.CampaignEpisode
import com.rotalex.videostudio.core.domain.CampaignFinding
import com.rotalex.videostudio.core.domain.CampaignReport
import com.rotalex.videostudio.core.engine.series.SeriesInput
import java.nio.file.Files
import java.nio.file.Path
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/**
 * Weekly campaigns (legacy T42): one campaign per account per week —
 * the week's episodes from the calendar plan, the fixed bio CTA and
 * the per-day checklist. The calendar is the single cadence source
 * (built in-process through the calendar planner, all published
 * included); the tool invents no topics and reports inventory gaps
 * as findings (`C4`/`C6` avisos, `C5` broken slots).
 */
class CampaignPlanner(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    /**
     * Anchors a requested start to its Monday. Returns the anchored
     * Monday and the findings produced on the way (`C1-fecha` when
     * [requested] could not be parsed — the caller supplies the
     * fallback Monday in that case — and `C2-reanclada` when the
     * request was not a Monday).
     */
    fun anchorWeek(requested: LocalDate?): Pair<LocalDate, List<CampaignFinding>> {
        if (requested == null) return nextMonday() to emptyList()
        if (requested.dayOfWeek == DayOfWeek.MONDAY) return requested to emptyList()
        val monday = requested.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return monday to listOf(
            CampaignFinding(
                severity = "AVISO",
                rule = "C2-reanclada",
                detail = "--desde $requested is not a Monday: campaign anchored to Monday $monday",
            ),
        )
    }

    /** The next Monday strictly after today (UTC-3), the legacy default. */
    fun nextMonday(): LocalDate =
        com.rotalex.videostudio.core.engine.calendar.CalendarPlanner.nextMonday(
            LocalDate.now(java.time.ZoneOffset.ofHours(-3)),
        )

    fun build(
        week: LocalDate,
        planEntries: List<CalendarEntry>,
        bios: Map<String, String>,
        series: List<SeriesInput>,
        scriptSlugs: Set<String>,
    ): CampaignReport {
        val findings = mutableListOf<CampaignFinding>()
        val weekEnd = week.plusDays(6)
        val weekPlan = planEntries.filter { entry ->
            entry.date >= week.toString() && entry.date <= weekEnd.toString()
        }
        val seriesBySlug = mutableMapOf<String, Pair<String, Int>>()
        for (input in series) {
            for (episode in input.episodes) {
                val slug = episode.slug?.takeIf { it.isNotBlank() } ?: continue
                seriesBySlug.putIfAbsent(slug, input.name to episode.n)
            }
        }

        val accounts = (bios.keys + weekPlan.map { it.account }).toSortedSet()
        val campaigns = accounts.map { account ->
            val slots = weekPlan.filter { it.account == account }.sortedBy { it.date }
            val fixedCta = bios[account] ?: ""
            if (slots.isEmpty()) {
                findings += CampaignFinding(
                    severity = "AVISO",
                    rule = "C4-cuenta-sin-slots",
                    detail = "$account: no videos in the week of $week — that account campaign stays empty",
                )
                return@map Campaign(
                    account = account,
                    week = week.toString(),
                    fixedCta = fixedCta,
                    note = "no planned content",
                )
            }
            val episodes = slots.map { entry ->
                if (entry.slug.isNotBlank() && entry.slug !in scriptSlugs) {
                    findings += CampaignFinding(
                        severity = "FAIL",
                        rule = "C5-slot-roto",
                        detail = "$account ${entry.date}: slot slug '${entry.slug}' does not exist in guiones/",
                    )
                }
                val seriesInfo = seriesBySlug[entry.slug]
                CampaignEpisode(
                    date = entry.date,
                    slug = entry.slug,
                    topic = entry.topic,
                    series = seriesInfo?.first ?: "(loose script)",
                    ep = seriesInfo?.second,
                    schedules = entry.schedules,
                )
            }
            if (slots.size < 3) {
                findings += CampaignFinding(
                    severity = "AVISO",
                    rule = "C6-campana-corta",
                    detail = "$account: campaign of ${slots.size} EP(s) — the ideal shape is 3: " +
                        "add scripts to the matrix (inventory, not breakage)",
                )
            }
            val weeklyTopic = episodes.mapNotNull { episode ->
                if (episode.series == "(loose script)") null else episode.series
            }.joinToString("; ").ifEmpty { "(mixed)" }
            Campaign(
                account = account,
                week = week.toString(),
                fixedCta = fixedCta,
                weeklyTopic = weeklyTopic,
                episodes = episodes,
                slots = slots.size,
            )
        }

        return CampaignReport(
            week = week.toString(),
            campaigns = campaigns,
            findings = findings,
        )
    }

    /** Renders the week file markdown (legacy `campanas/<monday>.md`). */
    fun renderWeek(report: CampaignReport): String {
        val week = LocalDate.parse(report.week)
        val lines = mutableListOf<String>()
        lines += "# Campaigns of the week of ${report.week} (to ${week.plusDays(6)})"
        lines += "(auto-generated by `video-studio campaign` — DO NOT edit by hand)"
        lines += ""
        for (campaign in report.campaigns) {
            lines += "## ${campaign.account}"
            lines += "- Fixed CTA of the week: \"${campaign.fixedCta}\" (from the bio)"
            lines += "- Topic: ${campaign.weeklyTopic ?: "(none planned)"}"
            for (episode in campaign.episodes) {
                val schedules = episode.schedules.entries
                    .joinToString(" · ") { (platform, time) -> "$platform $time" }
                lines += "- **${episode.date}** EP${episode.ep ?: "-"} " +
                    "\"${episode.topic}\" (${episode.series}) — $schedules"
            }
            lines += "- Checklist per publication day:"
            for ((key, description) in DAILY_CHECKLIST) {
                lines += "  - [ ] $key: $description"
            }
            lines += ""
        }
        return lines.joinToString("\n")
    }

    /** Week campaigns output directory inside a payload. */
    fun campaignsDir(payloadRoot: Path): Path =
        payloadRoot.resolve("fabrica-guiones").resolve("campanas")

    /**
     * Reads the bio offers (`bio_por_cuenta.oferta`) from the legacy
     * `cuentas.yml`. Null when the legacy file does not exist.
     */
    fun readLegacyBios(payloadRoot: Path): Map<String, String>? {
        val file = payloadRoot.resolve("fabrica-guiones").resolve("cuentas.yml")
        if (!Files.isRegularFile(file)) return null
        val parsed = yaml.decodeFromString<LegacyCuentasBios>(Files.readString(file))
        return parsed.bios.mapValues { (_, bio) -> bio.oferta ?: "" }
    }

    @Serializable
    private data class LegacyCuentasBios(
        @SerialName("bio_por_cuenta") val bios: Map<String, LegacyBio> = emptyMap(),
    )

    @Serializable
    private data class LegacyBio(
        val oferta: String? = null,
    )

    companion object {
        val DAILY_CHECKLIST = listOf(
            "publish" to "upload the video with the kit (publish-kit caption + platform cover)",
            "first-hour" to "answer ALL comments of the first hour with the tone playbook",
            "closing" to "record the day row in metricas.csv (T9: views, retention, source)",
        )
    }
}
