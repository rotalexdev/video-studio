package com.rotalex.videostudio.core.engine.topics

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.RadarTopicIdea
import com.rotalex.videostudio.core.engine.script.normalizeLegacyText
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import com.rotalex.videostudio.core.engine.vault.DifflibRatio
import com.rotalex.videostudio.core.engine.verify.SearchProvider
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray

/**
 * Topic radar (legacy T11): runs the editable query catalogue
 * through web search, ranks findings with hook heuristics
 * (number, question, contrast, study signal, recency),
 * deduplicates near-identical titles and drafts raw briefs for the
 * best ideas of each account. Raw means raw: editorial review
 * (bible, collision, claim verification) gates production.
 */
class TopicRadar(
    private val searchProvider: SearchProvider,
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    /** The editable query catalogue of a payload. */
    fun readQueries(payloadRoot: Path): Pair<Map<String, List<String>>, List<String>> {
        val file = payloadRoot.resolve("fabrica-guiones").resolve("radar").resolve("consultas.yml")
        require(Files.isRegularFile(file)) { "Query catalogue not found: $file" }
        val parsed = yaml.decodeFromString<LegacyConsultas>(Files.readString(file))
        return parsed.byAccount to parsed.generales
    }

    /** Heuristic hook score of one search result (legacy `score_idea`). */
    fun scoreIdea(title: String, snippet: String): Int {
        val normalized = normalizeLegacyText("$title $snippet")
        var score = 0
        if (normalized.any { it.isDigit() }) score += 3
        if ('?' in title) score += 2
        if (HOOK_WORDS.any { it in normalized }) score += 2
        if (STUDY_WORDS.any { it in normalized }) score += 2
        if ("2026" in normalized) score += 1
        if (title.length > 120) score -= 2
        if (title.startsWith("Is this") || "reddit" in title.lowercase()) score -= 2
        return score
    }

    /** Deterministic dedupe: Jaccard > 0.7 or difflib ratio > 0.85 against any kept title. */
    fun dedupe(ideas: List<RadarTopicIdea>): List<RadarTopicIdea> {
        val out = mutableListOf<RadarTopicIdea>()
        val keptTokens = mutableListOf<Set<String>>()
        for (idea in ideas) {
            val tokens = SeriesPlanner.contentTokens(idea.title).toSet()
            var duplicate = false
            for ((index, kept) in out.withIndex()) {
                val keptSet = keptTokens[index]
                if (keptSet.isEmpty() || tokens.isEmpty()) continue
                val jaccard = keptSet.intersect(tokens).size.toDouble() /
                    keptSet.union(tokens).size
                if (jaccard > 0.7 ||
                    DifflibRatio.ratio(
                        normalizeLegacyText(kept.title),
                        normalizeLegacyText(idea.title),
                    ) > 0.85
                ) {
                    duplicate = true
                    break
                }
            }
            if (!duplicate) {
                out += idea
                keptTokens += tokens
            }
        }
        return out
    }

    /**
     * Runs every query (8 results each), scores, deduplicates and
     * sorts by descending score (stable). Returns ideas + search count.
     */
    fun runQueries(
        queriesByAccount: Map<String, List<String>>,
        generalQueries: List<String>,
    ): Pair<List<RadarTopicIdea>, Int> {
        val ideas = mutableListOf<RadarTopicIdea>()
        var searches = 0
        for ((account, queries) in queriesByAccount) {
            for (query in queries) {
                searches++
                for (result in searchProvider.search(query, 8)) {
                    ideas += RadarTopicIdea(
                        title = result.title,
                        snippet = result.snippet,
                        url = result.url,
                        host = result.host,
                        account = account,
                        score = scoreIdea(result.title, result.snippet),
                    )
                }
            }
        }
        for (query in generalQueries) {
            searches++
            for (result in searchProvider.search(query, 8)) {
                ideas += RadarTopicIdea(
                    title = result.title,
                    snippet = result.snippet,
                    url = result.url,
                    host = result.host,
                    account = "(general)",
                    score = scoreIdea(result.title, result.snippet),
                )
            }
        }
        return dedupe(ideas).sortedByDescending { it.score } to searches
    }

    /** Trims trailing functional-stopword tails from a fetched title. */
    fun cleanTitle(title: String): String {
        val parts = title.split(WHITESPACE).filter { it.isNotEmpty() }.toMutableList()
        var trimmed = false
        while (parts.isNotEmpty()) {
            val last = parts.last().lowercase().trim(*TITLE_EDGE_CHARS)
            if (last in STOP_FUNCTIONS) {
                parts.removeAt(parts.lastIndex)
                trimmed = true
            } else {
                break
            }
        }
        return parts.joinToString(" ") + if (trimmed) "…" else ""
    }

    /**
     * The clean 2-4 word content domain of a title, or null when the
     * title yields none (the brief then says so instead of inventing).
     */
    fun domainOf(title: String): String? {
        val cleaned = title.replace('¿', ' ').replace('?', ' ')
        val words = cleaned.split(WHITESPACE).filter { it.isNotEmpty() }
        val limpias = mutableListOf<String?>()
        for (part in words) {
            val word = part.trim(*TITLE_EDGE_CHARS)
            if (word.isEmpty() || word.length <= 2 || word.lowercase() in STOP_FUNCTIONS) {
                limpias += null
                continue
            }
            if (word.any { it.isDigit() }) {
                limpias += null
                continue
            }
            limpias += if (word.any { it.isUpperCase() } && word.none { it.isLowerCase() }) {
                word.lowercase()
            } else {
                word
            }
        }
        var best: List<String>? = null
        var run = mutableListOf<String>()
        for (word in limpias + listOf<String?>(null)) {
            if (word != null) {
                run += word
            } else {
                if (run.size in 2..4 && (best == null || run.size > best.size)) {
                    best = run.toList()
                }
                run = mutableListOf()
            }
        }
        if (best == null) return null
        val text = best.joinToString(" ")
        if (listOf("por que", "deja de", "nunca").any { it in normalizeLegacyText(text) }) {
            return null
        }
        return text
    }

    /** First numbered sentence of a snippet with any leading date stripped. */
    fun hookWithNumber(snippet: String): String? {
        for (sentence in SENTENCE_REGEX.split(snippet.replace('\n', ' '))) {
            if (sentence.any { it.isDigit() } && sentence.length > 15) {
                var clean = DATE_PREFIX_REGEX.replace(sentence.trim(), "")
                if (clean.length > 120) {
                    clean = clean.take(120).substringBeforeLast(" ", clean.take(120)) + "…"
                }
                return clean.ifEmpty { null }
            }
        }
        return null
    }

    /**
     * The raw brief lines of one idea for its account format
     * (second format when [index] is odd), or null when the account
     * declares no formats.
     */
    fun briefLines(
        idea: RadarTopicIdea,
        accountId: String,
        personality: String,
        index: Int,
    ): List<String>? {
        val formats = FORMATS_BY_ACCOUNT[accountId] ?: return null
        val (format, skeleton) = formats[index % formats.size]
        val title = cleanTitle(idea.title)
        val domain = domainOf(idea.title)
        val numberHook = hookWithNumber(idea.snippet)
        val lines = mutableListOf<String>()
        lines += "### Brief: ${domain ?: title.take(60)}"
        lines += "- account: $accountId · tone: $personality"
        lines += "- raw angle: $title"
        lines += "- suggested format: $format (beats are guides, not a script)"
        lines += "- skeleton: " + skeleton.joinToString(" → ")
        if (numberHook != null) {
            lines += "- possible hook A (source fact): \"$numberHook\""
        } else {
            lines += "- possible hook A (the title as myth): \"$title\""
        }
        if (domain != null) {
            lines += "- possible hook B (account pattern): \"${domain.replaceFirstChar { it.uppercase() }}: " +
                "lo que nadie aplica.\""
        } else {
            lines += "- possible hook B: define by hand (the title yields no clean domain)"
        }
        lines += "- source: ${idea.url}"
        lines += "- before the factory: draft with the bible (T14), collision check (T15), " +
            "claim verification (T12)"
        lines += ""
        return lines
    }

    /**
     * Renders the full radar markdown report for a snapshot date.
     */
    fun renderReport(
        dateIso: String,
        ideas: List<RadarTopicIdea>,
        searches: Int,
        queriesByAccount: Map<String, List<String>>,
        personalities: Map<String, String>,
        includeBriefs: Boolean,
    ): String {
        val lines = mutableListOf<String>()
        lines += "# Topic radar — snapshot $dateIso"
        lines += "$searches searches · ${ideas.size} unique ideas after dedupe."
        lines += ""
        lines += "RAW material: briefs require drafting (bible T14), collision"
        lines += "check (T15) and claim verification (T12)."
        lines += ""
        lines += "## Global ranking (top 20)"
        lines += ""
        lines += "| score | account | title |"
        lines += "|---|---|---|"
        for (idea in ideas.take(20)) {
            lines += "| ${idea.score} | ${idea.account} | ${idea.title.take(80)} |"
        }
        if (includeBriefs) {
            lines += ""
            lines += "## Raw briefs (top 2 per account)"
            lines += ""
            for (accountId in queriesByAccount.keys) {
                val ranked = ideas.filter { it.account == accountId }.take(2)
                for ((index, idea) in ranked.withIndex()) {
                    briefLines(idea, accountId, personalities[accountId] ?: "", index)
                        ?.let { lines += it }
                }
            }
        }
        return lines.joinToString("\n")
    }

    /** Reads a cached snapshot ideas file (`<date>_resultados.json`). */
    fun readCachedIdeas(file: Path): Pair<List<RadarTopicIdea>, Int> {
        val root = Json.parseToJsonElement(Files.readString(file)) as? JsonObject
            ?: throw IllegalArgumentException("cache is not a JSON object: $file")
        val searches = ((root["busquedas"]) as? JsonPrimitive)?.intOrNull ?: 0
        val ideas = (root["ideas"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                RadarTopicIdea(
                    title = obj.stringField("titulo") ?: obj.stringField("title") ?: "",
                    snippet = obj.stringField("snippet") ?: "",
                    url = obj.stringField("url") ?: "",
                    host = obj.stringField("host") ?: "",
                    account = obj.stringField("cuenta") ?: obj.stringField("account") ?: "",
                    score = ((obj["score"]) as? JsonPrimitive)?.intOrNull ?: 0,
                )
            }
            ?: emptyList()
        return ideas to searches
    }

    private fun JsonObject.stringField(name: String): String? =
        ((this[name]) as? JsonPrimitive)?.contentOrNull

    @Serializable
    private data class LegacyConsultas(
        @SerialName("por_cuenta") val byAccount: Map<String, List<String>> = emptyMap(),
        val generales: List<String> = emptyList(),
    )

    companion object {
        val HOOK_WORDS = listOf(
            "por que", "como", "deja de", "dejar de", "nunca", "error",
            "mito", "secreto", "regla", "verdad", "nadie", "stop", "dejan",
        )
        val STUDY_WORDS = listOf(
            "estudio", "datos", "estadistica", "investigacion",
            "encuesta", "analisis", "cientifico", "investigadores",
        )

        /**
         * Formats each legacy account already masters, with beat
         * skeletons (legacy editorial data, kept verbatim).
         */
        val FORMATS_BY_ACCOUNT: Map<String, List<Pair<String, List<String>>>> = mapOf(
            "mentalidad_feroz" to listOf(
                "stat-rush" to listOf("hook-num: dato brutal", "dato-2", "dato-3", "cierre: qué significa", "cta: aplicá hoy"),
                "myth-tear" to listOf("hook-mito: el mito de frente", "porque-falla", "dato que desmonta", "verdad operativa", "cta: arreglá la estructura"),
            ),
            "estoico_diario" to listOf(
                "method-steps" to listOf("promesa alcanzable", "paso-1", "paso-2", "paso-3", "cierre-cta: arrancá la semana"),
                "story-turn" to listOf("hook de escena", "tensión", "giro", "lección", "cta suave: una pieza por día"),
            ),
            "riqueza_mental" to listOf(
                "concept-drop" to listOf("definición", "por qué nadie te lo cuenta", "aplicación de hoy", "eco final", "cta: seguí la cuenta"),
                "objection-chat" to listOf("la objeción (comentario real)", "la respuesta", "la prueba", "giro interactivo", "cta: contame + seguí la cuenta"),
            ),
        )

        private val STOP_FUNCTIONS = setOf(
            "de", "la", "los", "las", "del", "el", "un", "una", "unos", "unas",
            "que", "y", "o", "u", "en", "para", "con", "a", "al", "lo", "se",
            "su", "sus", "no", "es", "por", "como", "cómo", "qué",
            "más", "mas", "sobre", "tu", "tus", "te",
        )

        private val WHITESPACE = Regex("\\s+")
        private val SENTENCE_REGEX = Regex("(?<=[.!?])\\s+")
        private val DATE_PREFIX_REGEX = Regex(
            "^(Ene|Feb|Mar|Abr|May|Jun|Jul|Ago|Sep|Oct|Nov|Dic|Jan|Apr|Aug|Dec|Sept?)\\s+\\d{1,2},\\s+\\d{4}\\s*[—-]\\s*",
        )
        private val TITLE_EDGE_CHARS = charArrayOf('¿', '?', '¡', '!', '.', ',', ';', ':', '"', '-', '«', '»')
    }
}
