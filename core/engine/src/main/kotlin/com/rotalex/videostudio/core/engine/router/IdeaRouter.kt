package com.rotalex.videostudio.core.engine.router

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.RoutedIdea
import com.rotalex.videostudio.core.domain.RoutingFinding
import com.rotalex.videostudio.core.domain.RoutingReport
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.round
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * One series episode as a routing destination.
 */
data class EpisodeDestination(
    val seriesId: String? = null,
    val seriesName: String? = null,
    val account: String? = null,
    val n: Int = 0,
    val topic: String = "",
    val taken: Boolean = false,
    val tokens: Set<String> = emptySet(),
)

/**
 * One official script as a reinforcement destination.
 */
data class ScriptDestination(
    val slug: String,
    val account: String? = null,
    val topic: String = "",
    val tokens: Set<String> = emptySet(),
)

/**
 * One radar idea ready for routing (tokens over title + snippet head).
 */
data class RadarIdeaInput(
    val title: String,
    val snippet: String = "",
    val host: String = "",
) {
    val tokens: Set<String>
        get() = SeriesPlanner.contentTokens("$title ${snippet.take(400)}").toSet()
}

/**
 * Idea router (legacy T33): deterministically matches the latest
 * radar snapshot ideas against series episodes and official scripts
 * by content-token Jaccard similarity, proposing an `ep`,
 * `reinforcement` or `pool` destination per idea. It never edits
 * series or scripts — the operator moves the idea.
 */
class IdeaRouter(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun route(
        ideas: List<RadarIdeaInput>,
        episodes: List<EpisodeDestination>,
        scripts: List<ScriptDestination>,
        epThreshold: Double = DEFAULT_EP_THRESHOLD,
        refThreshold: Double = DEFAULT_REF_THRESHOLD,
    ): List<RoutedIdea> = ideas.map { idea ->
        val tokens = idea.tokens
        var bestEpisode: Pair<EpisodeDestination, Double>? = null
        for (destination in episodes) {
            val score = round3(jaccard(tokens, destination.tokens))
            if (score > 0 && (bestEpisode == null || score > bestEpisode.second)) {
                bestEpisode = destination to score
            }
        }
        var bestScript: Pair<ScriptDestination, Double>? = null
        for (destination in scripts) {
            val score = round3(jaccard(tokens, destination.tokens))
            if (score > 0 && (bestScript == null || score > bestScript.second)) {
                bestScript = destination to score
            }
        }

        val episodeWin = bestEpisode != null && bestEpisode.second >= epThreshold &&
            (bestScript == null || bestEpisode.second >= bestScript.second)
        val scriptWin = !episodeWin && bestScript != null && bestScript.second >= refThreshold

        when {
            episodeWin -> {
                val (destination, score) = bestEpisode!!
                RoutedIdea(
                    title = idea.title.take(110),
                    host = idea.host,
                    destinationType = "ep",
                    score = score,
                    seriesId = destination.seriesId,
                    seriesName = destination.seriesName,
                    account = destination.account,
                    episodeN = destination.n,
                    taken = destination.taken,
                    topic = destination.topic,
                    note = if (destination.taken) {
                        "EP${destination.n} already has a script: the match reinforces, does not replace"
                    } else {
                        null
                    },
                )
            }
            scriptWin -> {
                val (destination, score) = bestScript!!
                RoutedIdea(
                    title = idea.title.take(110),
                    host = idea.host,
                    destinationType = "reinforcement",
                    score = score,
                    account = destination.account,
                    slug = destination.slug,
                    topic = destination.topic,
                )
            }
            else -> RoutedIdea(
                title = idea.title.take(110),
                host = idea.host,
                destinationType = "pool",
                score = 0.0,
            )
        }
    }

    /**
     * Full run over a payload: latest radar snapshot, series files
     * (malformed ones fail `E3-serie-rota`) and official scripts.
     * [scriptInputs] supplies slug/account/topic/hook-voice per script
     * so the caller can reuse its script reader.
     */
    fun routePayload(
        payloadRoot: Path,
        scriptInputs: List<ScriptDestination>,
        epThreshold: Double = DEFAULT_EP_THRESHOLD,
        refThreshold: Double = DEFAULT_REF_THRESHOLD,
    ): RoutingReport {
        val findings = mutableListOf<RoutingFinding>()
        val fabrica = payloadRoot.resolve("fabrica-guiones")
        val snapshot = latestSnapshot(fabrica)
        val ideas = mutableListOf<RadarIdeaInput>()
        if (snapshot == null) {
            findings += RoutingFinding(
                severity = "FAIL",
                rule = "E1-sin-radar",
                detail = "no radar snapshots (radar/*_resultados.json) — run radar topics first",
            )
        } else {
            val parsed = runCatching {
                Json.parseToJsonElement(Files.readString(snapshot)) as? JsonObject
            }.getOrNull()
            if (parsed == null) {
                findings += RoutingFinding(
                    severity = "FAIL",
                    rule = "E2-radar-roto",
                    detail = "${snapshot.fileName}: unreadable JSON",
                )
            } else {
                val array = parsed["ideas"] as? JsonArray ?: JsonArray(emptyList())
                for (element in array) {
                    val obj = element as? JsonObject ?: continue
                    ideas += RadarIdeaInput(
                        title = obj.stringField("titulo") ?: "",
                        snippet = obj.stringField("snippet") ?: "",
                        host = obj.stringField("host") ?: "",
                    )
                }
            }
        }

        val (episodes, seriesFindings) = episodeDestinations(fabrica.resolve("series"))
        findings += seriesFindings

        val routed = route(ideas, episodes, scriptInputs, epThreshold, refThreshold)
        val poolCount = routed.count { it.destinationType == "pool" }
        if (ideas.isNotEmpty() && poolCount.toDouble() / ideas.size > 0.85) {
            findings += RoutingFinding(
                severity = "AVISO",
                rule = "E4-pool-grande",
                detail = "$poolCount/${ideas.size} ideas without match — consider raising " +
                    "thresholds or widening series/episodes",
            )
        }

        return RoutingReport(
            snapshot = snapshot?.fileName?.toString(),
            ideas = routed,
            epCount = routed.count { it.destinationType == "ep" },
            reinforcementCount = routed.count { it.destinationType == "reinforcement" },
            poolCount = poolCount,
            findings = findings,
        )
    }

    /** The most recent radar snapshot file of a payload, when present. */
    fun latestSnapshot(fabricaDir: Path): Path? {
        val radarDir = fabricaDir.resolve("radar")
        if (!Files.isDirectory(radarDir)) return null
        val snapshots = Files.list(radarDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith("_resultados.json") }
                .sorted()
                .toList()
        }
        return snapshots.lastOrNull()
    }

    private fun episodeDestinations(seriesDir: Path): Pair<List<EpisodeDestination>, List<RoutingFinding>> {
        if (!Files.isDirectory(seriesDir)) return emptyList<EpisodeDestination>() to emptyList()
        val files = Files.list(seriesDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".yml") }
                .sorted()
                .toList()
        }
        val destinations = mutableListOf<EpisodeDestination>()
        val findings = mutableListOf<RoutingFinding>()
        for (file in files) {
            val parsed = runCatching {
                yaml.decodeFromString<LegacySeriesFile>(Files.readString(file))
            }
            val series = parsed.getOrNull()
            if (series == null) {
                findings += RoutingFinding(
                    severity = "FAIL",
                    rule = "E3-serie-rota",
                    detail = "series/${file.fileName}: ${parsed.exceptionOrNull()?.message}",
                )
                continue
            }
            for (episode in series.episodios) {
                val topic = episode.tema ?: ""
                val angle = episode.angulo ?: ""
                destinations += EpisodeDestination(
                    seriesId = series.id,
                    seriesName = series.nombre,
                    account = series.cuenta,
                    n = episode.n,
                    topic = topic,
                    taken = !episode.guionSlug.isNullOrBlank(),
                    tokens = SeriesPlanner.contentTokens("$topic $angle").toSet(),
                )
            }
        }
        return destinations to findings
    }

    @Serializable
    private data class LegacySeriesFile(
        val id: String? = null,
        val nombre: String? = null,
        val cuenta: String? = null,
        val episodios: List<LegacyEpisodeFile> = emptyList(),
    )

    @Serializable
    private data class LegacyEpisodeFile(
        val n: Int = 0,
        val tema: String? = null,
        val angulo: String? = null,
        @SerialName("guion_slug") val guionSlug: String? = null,
    )

    companion object {
        const val DEFAULT_EP_THRESHOLD = 0.22
        const val DEFAULT_REF_THRESHOLD = 0.30

        /** Symmetric Jaccard similarity over token sets (0 when either is empty). */
        fun jaccard(first: Set<String>, second: Set<String>): Double {
            if (first.isEmpty() || second.isEmpty()) return 0.0
            return first.intersect(second).size.toDouble() / first.union(second).size
        }

        private fun round3(value: Double): Double = round(value * 1000) / 1000

        private fun JsonObject.stringField(name: String): String? =
            ((this[name]) as? JsonPrimitive)?.contentOrNull
    }
}
