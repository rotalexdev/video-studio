package com.rotalex.videostudio.core.engine.series

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.SeriesEpisodePlan
import com.rotalex.videostudio.core.domain.SeriesFinding
import com.rotalex.videostudio.core.domain.SeriesMatch
import com.rotalex.videostudio.core.domain.SeriesPlanEntry
import com.rotalex.videostudio.core.domain.SeriesPlanReport
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import com.rotalex.videostudio.core.engine.script.normalizeLegacyText
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.round
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/**
 * One series episode as read from a legacy series file.
 */
data class SeriesEpisodeInput(
    val n: Int = 0,
    val topic: String = "",
    val slug: String? = null,
    val published: Boolean = false,
)

/**
 * One legacy series file as read from disk.
 */
data class SeriesInput(
    val file: String,
    val account: String = "",
    val name: String = "",
    val premise: String = "",
    val episodes: List<SeriesEpisodeInput> = emptyList(),
)

/**
 * One official script as the series planner consumes it.
 */
data class SeriesScriptInput(
    val slug: String,
    val topic: String = "",
    val sha256: String,
)

/**
 * Series planner (legacy T16): derives every episode state from disk
 * (brief → script → sha-current package → published flag) and gates
 * numbering (G1), published-without-package (G2), dangling script
 * slugs (G3), brief-topic collisions against the matrix (G4, aviso)
 * and empty series (G5). Topic similarity is the legacy asymmetric
 * content-token overlap coefficient with threshold [OVERLAP_THRESHOLD].
 */
class SeriesPlanner(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun build(
        payloadRoot: Path,
        series: List<SeriesInput>,
        scripts: List<SeriesScriptInput>,
    ): SeriesPlanReport {
        val findings = mutableListOf<SeriesFinding>()
        fun fail(rule: String, detail: String) {
            findings += SeriesFinding(severity = "FAIL", rule = rule, detail = detail)
        }
        fun warning(rule: String, detail: String) {
            findings += SeriesFinding(severity = "AVISO", rule = rule, detail = detail)
        }

        val packageShas = ManifestIndex.scan(payloadRoot).map { it.sha256 }.toSet()
        val scriptBySlug = scripts.associateBy { it.slug }

        fun hasPackage(slug: String): Boolean {
            val script = scriptBySlug[slug] ?: return false
            return script.sha256 in packageShas
        }

        fun stateOf(episode: SeriesEpisodeInput): String {
            val slug = episode.slug?.takeIf { it.isNotBlank() }
            return if (episode.published) {
                if (slug != null && hasPackage(slug)) "published" else "published-no-package"
            } else if (slug != null) {
                if (hasPackage(slug)) "package" else "script"
            } else {
                "brief"
            }
        }

        val entries = series.map { input ->
            val account = input.account.ifEmpty { "-" }
            if (input.episodes.isEmpty()) {
                fail("G5-serie-con-eps", "${input.file}: no episodes")
            }
            val numbers = input.episodes.map { it.n }
            if (numbers != (1..numbers.size).toList()) {
                fail(
                    "G1-numeracion",
                    "${input.file}: episodes $numbers (expected 1..${numbers.size})",
                )
            }

            var nextEpisode: Int? = null
            val episodePlans = input.episodes.map { episode ->
                val state = stateOf(episode)
                val slug = episode.slug?.takeIf { it.isNotBlank() }
                if (slug != null && slug !in scriptBySlug) {
                    fail(
                        "G3-guion-existe",
                        "${input.file} EP${episode.n}: guion_slug '$slug' is not in guiones/",
                    )
                }
                if (state == "published-no-package") {
                    fail(
                        "G2-paquete-vigente",
                        "${input.file} EP${episode.n}: marked published without a sha-current package",
                    )
                }
                if (state == "brief") {
                    if (nextEpisode == null) nextEpisode = episode.n
                    for (script in scripts) {
                        val overlap = overlapCoefficient(episode.topic, script.topic)
                        if (overlap >= OVERLAP_THRESHOLD) {
                            warning(
                                "G4-colision-tema",
                                "${input.file} EP${episode.n} vs ${script.slug}: " +
                                    "overlap ${twoDecimals(overlap)} — close to the script topic, review the angle",
                            )
                        }
                    }
                }
                SeriesEpisodePlan(
                    n = episode.n,
                    topic = episode.topic,
                    slug = slug,
                    state = state,
                )
            }

            SeriesPlanEntry(
                account = account,
                name = input.name,
                file = input.file,
                premise = input.premise,
                episodes = episodePlans,
                nextEpisode = nextEpisode,
            )
        }

        return SeriesPlanReport(series = entries, findings = findings)
    }

    /**
     * Matches a new script topic against every series episode topic
     * (legacy `--nuevo` reporting; writes nothing).
     */
    fun matchNewTopic(topic: String, series: List<SeriesInput>): List<SeriesMatch> {
        val matches = mutableListOf<SeriesMatch>()
        for (input in series) {
            for (episode in input.episodes) {
                val overlap = overlapCoefficient(topic, episode.topic)
                if (overlap >= OVERLAP_THRESHOLD) {
                    matches += SeriesMatch(
                        seriesName = input.name,
                        account = input.account,
                        episodeN = episode.n,
                        overlap = twoDecimals(overlap),
                    )
                }
            }
        }
        return matches
    }

    /**
     * Reads the legacy series files of a payload (the `.yml` files of
     * its `fabrica-guiones/series` directory, sorted by file name).
     * Malformed files are skipped.
     */
    fun readSeries(payloadRoot: Path): List<SeriesInput> {
        val seriesDir = payloadRoot.resolve("fabrica-guiones").resolve("series")
        if (!Files.isDirectory(seriesDir)) return emptyList()
        val files = Files.list(seriesDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".yml") }
                .sorted()
                .toList()
        }
        return files.mapNotNull { file ->
            val parsed = runCatching {
                yaml.decodeFromString<LegacySeriesFile>(Files.readString(file))
            }.getOrNull() ?: return@mapNotNull null
            SeriesInput(
                file = file.fileName.toString(),
                account = parsed.cuenta ?: "",
                name = parsed.nombre ?: "",
                premise = parsed.premisa ?: "",
                episodes = parsed.episodios.map { episode ->
                    SeriesEpisodeInput(
                        n = episode.n,
                        topic = episode.tema ?: "",
                        slug = episode.guionSlug?.takeIf { it.isNotBlank() },
                        published = episode.publicado == true,
                    )
                },
            )
        }
    }

    @Serializable
    private data class LegacySeriesFile(
        val cuenta: String? = null,
        val nombre: String? = null,
        val premisa: String? = null,
        val episodios: List<LegacyEpisodeFile> = emptyList(),
    )

    @Serializable
    private data class LegacyEpisodeFile(
        val n: Int = 0,
        val tema: String? = null,
        @SerialName("guion_slug") val guionSlug: String? = null,
        val publicado: Boolean? = null,
    )

    companion object {
        const val OVERLAP_THRESHOLD = 0.55

        /**
         * The legacy asymmetric overlap coefficient:
         * |tokens(a) ∩ tokens(b)| / |tokens(a)|, 0 when either side
         * has no content tokens.
         */
        fun overlapCoefficient(first: String, second: String): Double {
            val firstTokens = contentTokens(first).toSet()
            val secondTokens = contentTokens(second).toSet()
            if (firstTokens.isEmpty() || secondTokens.isEmpty()) return 0.0
            return firstTokens.intersect(secondTokens).size.toDouble() / firstTokens.size
        }

        /**
         * Legacy content tokens: normalized (lowercase, no accents, no
         * punctuation), stopwords removed, tokens of length ≤ 2 kept
         * only when purely numeric.
         */
        fun contentTokens(text: String): List<String> =
            normalizeLegacyText(text).split(" ")
                .filter { it.isNotEmpty() }
                .filter { token -> token !in STOPWORDS && (token.length > 2 || token.all { c -> c.isDigit() }) }

        private fun twoDecimals(value: Double): Double = round(value * 100) / 100

        private val STOPWORDS = setOf(
            "de", "la", "el", "los", "las", "un", "una", "unos", "unas", "y", "o", "u",
            "que", "se", "es", "son", "por", "para", "con", "sin", "sobre", "como",
            "mas", "pero", "su", "sus", "le", "les", "lo", "al", "del", "en", "a",
            "no", "ni", "te", "me", "si", "ya", "esta", "este", "esto", "estos",
            "estas", "hay", "ha", "han", "fue", "ser", "era", "muy", "tambien",
            "cada", "cuando", "donde", "the", "of", "and", "tu", "vos", "yo", "mi",
            "hace", "hacer", "tiene", "tienen", "todo", "todos", "toda", "todas",
            "otro", "otra", "algo", "alguien", "nadie", "solo", "sola", "menos",
            "mismo", "misma", "ante", "tras", "via", "etc",
        )
    }
}
