package com.rotalex.videostudio.core.engine.verify

import com.rotalex.videostudio.core.domain.ClaimSource
import com.rotalex.videostudio.core.domain.ClaimVerification
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.script.normalizeLegacyText
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray

/** One web search result. */
data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String = "",
    val host: String = "",
)

/** Web search boundary: production is the legacy `z-ai` CLI below. */
fun interface SearchProvider {
    fun search(query: String, num: Int): List<SearchResult>
}

/**
 * Production search through the `z-ai function -n web_search` CLI,
 * parsing the JSON array out of stdout exactly like the legacy
 * `web_search` helper: every failure degrades to an empty result
 * list with a stderr aviso (never invented results).
 */
class ProcessSearchProvider(
    private val binary: String = "z-ai",
    private val timeoutSeconds: Long = 40,
) : SearchProvider {
    override fun search(query: String, num: Int): List<SearchResult> {
        val argsJson = Json.encodeToString(
            mapOf("query" to query, "num" to num),
        )
        val output = try {
            val process = ProcessBuilder(binary, "function", "-n", "web_search", "-a", argsJson)
                .redirectErrorStream(false)
                .start()
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                System.err.println("[aviso] web_search timeout/error: timed out after ${timeoutSeconds}s")
                return emptyList()
            }
            process.inputStream.bufferedReader().readText()
        } catch (error: Exception) {
            System.err.println("[aviso] web_search timeout/error: ${error.message}")
            return emptyList()
        }
        val start = output.indexOf('[')
        val end = output.lastIndexOf(']')
        if (start < 0 || end <= start) {
            System.err.println("[aviso] web_search no JSON for: ${query.take(60)}")
            return emptyList()
        }
        val raw = runCatching {
            Json.parseToJsonElement(output.substring(start, end + 1)).jsonArray
        }.getOrNull() ?: run {
            System.err.println("[aviso] web_search broken JSON for: ${query.take(60)}")
            return emptyList()
        }
        return raw.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            SearchResult(
                title = obj.stringField("name")?.trim().orEmpty(),
                url = obj.stringField("url")?.trim().orEmpty(),
                snippet = obj.stringField("snippet")?.trim().orEmpty(),
                host = obj.stringField("host_name")?.trim().orEmpty(),
            )
        }
    }

    private fun JsonObject.stringField(name: String): String? =
        ((this[name]) as? JsonPrimitive)?.contentOrNull
}

/**
 * Numeric claim detection and web corroboration (legacy T12):
 * patterns over percentages, proportions, multipliers and digits;
 * a claim is confirmed when some result shares at least 3 topic
 * tokens and the claim numbers (calibrated gates), doubtful on
 * partial overlap, and source-less otherwise. Internal channel
 * claims are never checked against the web.
 */
class ClaimVerifier(private val searchProvider: SearchProvider) {

    /** One extracted claim with its topic tokens. */
    data class Claim(
        val beatId: String,
        val voice: String,
        val nums: List<String>,
        val tokens: List<String>,
        val voiceTokens: List<String>,
        val internal: Boolean,
    )

    /** Extracts at most [maxClaims] numeric claims of a script, in beat order. */
    fun claimsOf(script: Script, maxClaims: Int): List<Claim> {
        val out = mutableListOf<Claim>()
        val topicTokens = SeriesPlanner.contentTokens(script.topic)
        for (beat in script.beats) {
            val voice = beat.voice
            val voiceNorm = normalizeLegacyText(voice)
            val onTextPercents = PERCENT_REGEX.findAll(beat.onText ?: "").map { it.value }.toList()
            val hasNumberWord = NUMBER_WORDS.any { word ->
                Regex("\\b${Regex.escape(word)}\\b").containsMatchIn(voiceNorm)
            }
            val isClaim = onTextPercents.isNotEmpty() ||
                DE_CADA_REGEX.containsMatchIn(voiceNorm) ||
                MULTIPLIERS.any { it in voiceNorm } ||
                DIGITS_REGEX.containsMatchIn(voiceNorm) ||
                (Regex("\\bveces\\b").containsMatchIn(voiceNorm) && hasNumberWord)
            if (!isClaim) continue
            val nums = (numbersOf(voice) + onTextPercents.map { it.replace("%", "").trim() })
                .toSortedSet()
            val voiceTokens = SeriesPlanner.contentTokens(voice).filter { token ->
                token.replace(".", "").all { it.isDigit() }.not() && token !in GENERIC_TOKENS
            }
            out += Claim(
                beatId = beat.id.ifEmpty { "-" },
                voice = voice,
                nums = nums.toList(),
                tokens = voiceTokens + topicTokens,
                voiceTokens = voiceTokens,
                internal = INTERNAL_ORIGINS.any { it in voiceNorm },
            )
            if (out.size >= maxClaims) break
        }
        return out
    }

    /** Verifiable numbers of a text as digit strings (legacy `numeros_de`). */
    fun numbersOf(text: String): Set<String> {
        val nums = DIGITS_WITH_DECIMAL_REGEX.findAll(text).map { it.value }.toMutableSet()
        for (token in normalizeLegacyText(text).split(" ")) {
            NUMBER_WORD_VALUES[token]?.let { nums += it }
        }
        return nums
    }

    /** Verifies one claim against the web (or marks it internal). */
    fun verify(claim: Claim): ClaimVerification {
        if (claim.internal) {
            return ClaimVerification(
                beat = claim.beatId,
                voice = claim.voice,
                nums = claim.nums,
                state = "INTERNAL",
                sources = emptyList(),
                note = "channel's own claim (internal survey): not checked against the web",
            )
        }
        val topicTokens = claim.tokens.filter { it !in claim.voiceTokens }
        val query = normalizeLegacyText(claim.voice).take(130) + " " + topicTokens.take(3).joinToString(" ")
        val results = searchProvider.search(query.trim(), 8)
        val requiredNums = if (claim.nums.isNotEmpty()) minOf(2, claim.nums.size) else 1

        val confirmed = mutableListOf<Pair<Int, SearchResult>>()
        val doubtful = mutableListOf<Pair<Int, SearchResult>>()
        for (result in results) {
            val normalized = normalizeLegacyText("${result.title} ${result.snippet}")
            val numHits = claim.nums.count { num ->
                Regex("\\b${Regex.escape(num)}\\b").containsMatchIn(normalized)
            }
            val shared = (claim.tokens.toSet() intersect
                SeriesPlanner.contentTokens(normalized).toSet()).size
            when {
                shared >= MIN_TOPIC_TOKENS && numHits >= requiredNums ->
                    confirmed += shared to result
                shared >= MIN_TOPIC_TOKENS && numHits >= 1 ->
                    confirmed += shared to result
                shared >= MIN_TOPIC_TOKENS ->
                    doubtful += shared to result
                numHits >= requiredNums && shared >= 1 ->
                    doubtful += shared to result
            }
        }
        confirmed.sortByDescending { it.first }
        doubtful.sortByDescending { it.first }

        fun realUrl(result: SearchResult): Boolean =
            !result.url.startsWith(GOOGLE_GOTO_PREFIX)

        val (state, best) = when {
            confirmed.isNotEmpty() -> "CONFIRMED" to (
                confirmed.map { it.second }.filter { realUrl(it) }.take(2)
                    .ifEmpty { listOf(confirmed.first().second) }
                )
            doubtful.isNotEmpty() -> "DOUBTFUL" to (
                doubtful.map { it.second }.filter { realUrl(it) }.take(2)
                    .ifEmpty { listOf(doubtful.first().second) }
                )
            else -> "NO_SOURCE" to emptyList()
        }
        return ClaimVerification(
            beat = claim.beatId,
            voice = claim.voice,
            nums = claim.nums,
            state = state,
            sources = best.map { result ->
                ClaimSource(
                    url = result.url,
                    title = result.title,
                    snippet = result.snippet.take(180),
                )
            },
        )
    }

    /** Extracts and verifies all claims of a script. */
    fun verifyScript(script: Script, maxClaims: Int = DEFAULT_MAX_CLAIMS): List<ClaimVerification> =
        claimsOf(script, maxClaims).map { verify(it) }

    companion object {
        const val DEFAULT_MAX_CLAIMS = 6
        const val MIN_TOPIC_TOKENS = 3
        const val GOOGLE_GOTO_PREFIX = "https://www.google.com/goto"

        val MULTIPLIERS = listOf("duplica", "triplica", "cuadruplica", "duplican", "triplican")
        val INTERNAL_ORIGINS = listOf("encuesta", "nuestra", "nuestro", "del canal")

        /** Spanish number words mapped to digits (legacy PALABRAS_NUM). */
        val NUMBER_WORD_VALUES = mapOf(
            "mitad" to "0.5", "uno" to "1", "un" to "1", "dos" to "2", "tres" to "3",
            "cuatro" to "4", "cinco" to "5", "seis" to "6", "siete" to "7", "ocho" to "8",
            "nueve" to "9", "diez" to "10", "once" to "11", "doce" to "12", "quince" to "15",
            "veinte" to "20", "treinta" to "30", "cincuenta" to "50", "sesenta" to "60",
            "setenta" to "70", "ochenta" to "80", "noventa" to "90", "cien" to "100",
            "ciento" to "100", "mil" to "1000",
        )

        /** Verifiable number words (legacy excludes un/uno/mitad). */
        val NUMBER_WORDS: Set<String> =
            NUMBER_WORD_VALUES.keys - setOf("un", "uno", "mitad")

        /** Generic time/common tokens that never corroborate a topic. */
        val GENERIC_TOKENS = setOf(
            "dia", "dias", "semana", "semanas", "hora", "horas", "minuto", "minutos",
            "antes", "despues", "ganas", "hoy", "siempre", "nunca", "ano", "anos",
            "mes", "meses", "manana", "noche", "vida", "mundo", "forma", "manera",
            "cosa", "cosas", "gente", "personas", "dia.", "via",
        )

        private val PERCENT_REGEX = Regex("\\d+\\s?%")
        private val DE_CADA_REGEX = Regex("\\bde cada\\b")
        private val DIGITS_REGEX = Regex("\\d{1,4}\\b")
        private val DIGITS_WITH_DECIMAL_REGEX = Regex("\\d{1,4}(?:\\.\\d+)?")
    }
}
