package com.rotalex.videostudio.core.engine.calendar

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.CalendarAccountInput
import com.rotalex.videostudio.core.domain.CalendarEntry
import com.rotalex.videostudio.core.domain.CalendarFinding
import com.rotalex.videostudio.core.domain.CalendarReport
import com.rotalex.videostudio.core.engine.manifest.ManifestEntry
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/**
 * One ready script as the calendar consumes it: slug, account, topic
 * and the sha256 of its source file bytes (the freshness key against
 * the package manifests).
 */
data class CalendarScriptInput(
    val slug: String,
    val account: String,
    val topic: String = "",
    val sha256: String,
)

/**
 * Publication calendar (legacy T23): turns ready packages (script with
 * a sha-matching package in `salidas/`) into a concrete plan — one
 * video per account per day from the start date, with staggered
 * per-platform times (tiktok +0, reels +30, shorts +60). Already
 * published slugs (present in `metricas/metricas.csv`) are excluded
 * unless [build] is told to include them.
 *
 * Gate findings: `C1-horario` FAIL per ready video of an account
 * without a base publication time, `C4-cuenta-registrada` AVISO per
 * ready script whose account is not registered, and `C3-dia-cuenta`
 * FAIL if the plan ever places two videos of one account on a day
 * (impossible by construction; kept as the honest legacy assert).
 */
class CalendarPlanner(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun build(
        payloadRoot: Path,
        from: LocalDate,
        accounts: List<CalendarAccountInput>,
        scripts: List<CalendarScriptInput>,
        includePublished: Boolean = false,
    ): CalendarReport {
        val findings = mutableListOf<CalendarFinding>()
        fun fail(rule: String, detail: String) {
            findings += CalendarFinding(severity = "FAIL", rule = rule, detail = detail)
        }
        fun warning(rule: String, detail: String) {
            findings += CalendarFinding(severity = "AVISO", rule = rule, detail = detail)
        }

        val manifests = ManifestIndex.scan(payloadRoot)
        val packageBySha = LinkedHashMap<String, ManifestEntry>()
        for (entry in manifests) {
            packageBySha.putIfAbsent(entry.sha256, entry)
        }
        val published = publishedSlugs(payloadRoot)
        val episodeBySlug = episodeBySlug(payloadRoot)

        val registered = accounts.map { it.account }.toSet()
        val readyByAccount = LinkedHashMap<String, MutableList<ReadyVideo>>()
        for (account in accounts) {
            readyByAccount[account.account] = mutableListOf()
        }
        for (script in scripts) {
            val pkg = packageBySha[script.sha256] ?: continue
            if (script.account !in registered) {
                warning(
                    "C4-cuenta-registrada",
                    "${script.slug}: account '${script.account}' is not registered",
                )
                continue
            }
            if (!includePublished && script.slug in published) continue
            readyByAccount.getValue(script.account) += ReadyVideo(
                slug = script.slug,
                topic = script.topic,
                folder = pkg.folder,
                durationS = pkg.durationS,
                kitReady = kitReady(payloadRoot, pkg.folder),
            )
        }
        for (videos in readyByAccount.values) {
            videos.sortBy { it.slug }
        }

        val entries = mutableListOf<CalendarEntry>()
        for (account in accounts) {
            val videos = readyByAccount.getValue(account.account)
            val baseTime = account.schedule.takeIf { isValidTime(it) }
            if (baseTime == null) {
                for (video in videos) {
                    fail(
                        "C1-horario",
                        "${account.account}: no base time in publication schedule " +
                            "(ready videos: ${videos.size})",
                    )
                }
                continue
            }
            // One video per account per day: consecutive days from `from`.
            var day = from
            for (video in videos) {
                val schedules = LinkedHashMap<String, String>()
                for ((platform, offsetMinutes) in PLATFORM_STAGGER) {
                    schedules[platform] = hhmmPlus(baseTime, offsetMinutes)
                }
                entries += CalendarEntry(
                    date = day.toString(),
                    account = account.account,
                    slug = video.slug,
                    topic = video.topic,
                    durationS = video.durationS,
                    series = episodeBySlug[video.slug],
                    schedules = schedules,
                    folder = video.folder,
                    kitReady = video.kitReady,
                )
                day = day.plusDays(1)
            }
        }
        entries.sortWith(compareBy<CalendarEntry> { it.date }.thenBy { it.account })

        // C3 honesty assert (legacy gate): no date/account may repeat.
        val seen = mutableMapOf<Pair<String, String>, Int>()
        for (entry in entries) {
            val key = entry.date to entry.account
            seen[key] = (seen[key] ?: 0) + 1
        }
        for ((key, count) in seen) {
            if (count > 1) {
                fail("C3-dia-cuenta", "${key.second} has $count videos on ${key.first}")
            }
        }

        return CalendarReport(
            from = from.toString(),
            entries = entries,
            findings = findings,
        )
    }

    private data class ReadyVideo(
        val slug: String,
        val topic: String,
        val folder: String,
        val durationS: Double?,
        val kitReady: Boolean,
    )

    private fun kitReady(payloadRoot: Path, folder: String): Boolean {
        val publishDir = payloadRoot.resolve("fabrica-guiones")
            .resolve("salidas").resolve(folder).resolve("publish")
        if (!Files.isDirectory(publishDir)) return false
        return Files.list(publishDir).use { stream -> stream.findAny().isPresent }
    }

    private fun publishedSlugs(payloadRoot: Path): Set<String> {
        val file = payloadRoot.resolve("fabrica-guiones")
            .resolve("metricas").resolve("metricas.csv")
        if (!Files.isRegularFile(file)) return emptySet()
        val out = mutableSetOf<String>()
        for (line in Files.readString(file).lineSequence()) {
            if (line.isBlank() || line.startsWith("#")) continue
            val columns = line.split(",")
            if (columns.size < 2) continue
            val slug = columns[1].trim()
            if (slug.isNotEmpty() && slug != "fecha") out += slug
        }
        return out
    }

    private fun episodeBySlug(payloadRoot: Path): Map<String, String> {
        val seriesDir = payloadRoot.resolve("fabrica-guiones").resolve("series")
        if (!Files.isDirectory(seriesDir)) return emptyMap()
        val files = Files.list(seriesDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".yml") }
                .sorted()
                .toList()
        }
        val out = LinkedHashMap<String, String>()
        for (file in files) {
            val series = runCatching {
                yaml.decodeFromString<LegacySeriesFile>(Files.readString(file))
            }.getOrNull() ?: continue
            for (episode in series.episodios) {
                val slug = episode.guionSlug?.takeIf { it.isNotBlank() } ?: continue
                out.putIfAbsent(slug, "EP${episode.n} of ${series.nombre}")
            }
        }
        return out
    }

    @Serializable
    private data class LegacySeriesFile(
        val nombre: String = "",
        val episodios: List<LegacyEpisodeFile> = emptyList(),
    )

    @Serializable
    private data class LegacyEpisodeFile(
        val n: Int = 0,
        @SerialName("guion_slug") val guionSlug: String? = null,
    )

    companion object {
        private val PLATFORM_STAGGER = listOf("tiktok" to 0, "reels" to 30, "shorts" to 60)

        /**
         * Adds minutes to an `HH:mm` time, wrapping around midnight —
         * the legacy `hhmm_plus`.
         */
        fun hhmmPlus(time: String, minutes: Int): String {
            val parts = time.split(":")
            val total = parts[0].toInt() * 60 + parts[1].toInt() + minutes
            return "%02d:%02d".format((total / 60) % 24, total % 60)
        }

        fun isValidTime(time: String): Boolean {
            val parts = time.split(":")
            if (parts.size != 2) return false
            val hour = parts[0].toIntOrNull() ?: return false
            val minute = parts[1].toIntOrNull() ?: return false
            return hour in 0..23 && minute in 0..59
        }

        /**
         * The next Monday strictly after [today] — the legacy default
         * plan start (if today is Monday, one week later).
         */
        fun nextMonday(today: LocalDate): LocalDate {
            val days = (8 - today.dayOfWeek.value) % 7
            return today.plusDays((if (days == 0) 7 else days).toLong())
        }

        /**
         * Reads the legacy account ids and publication times from
         * `<payload>/fabrica-guiones/cuentas.yml`, in file order.
         * Returns null when the legacy file does not exist.
         */
        fun legacyAccounts(
            payloadRoot: Path,
            yaml: Yaml = Yaml(
                configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
            ),
        ): List<CalendarAccountInput>? {
            val file = payloadRoot.resolve("fabrica-guiones").resolve("cuentas.yml")
            if (!Files.isRegularFile(file)) return null
            val parsed = yaml.decodeFromString<LegacyCuentasFile>(Files.readString(file))
            return parsed.cuentas.map { account ->
                CalendarAccountInput(
                    account = account.id,
                    schedule = parsed.publications[account.id]?.horario ?: "",
                )
            }
        }

        @Serializable
        private data class LegacyCuentasFile(
            val cuentas: List<LegacyCuenta> = emptyList(),
            @SerialName("publicacion_por_cuenta") val publications: Map<String, LegacyPublication> = emptyMap(),
        )

        @Serializable
        private data class LegacyCuenta(
            val id: String,
        )

        @Serializable
        private data class LegacyPublication(
            val horario: String = "",
        )
    }
}
