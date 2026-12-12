package com.rotalex.videostudio.core.engine.livesources

import com.rotalex.videostudio.core.domain.LiveSourceFinding
import com.rotalex.videostudio.core.domain.LiveSourceResult
import com.rotalex.videostudio.core.domain.LiveSourcesReport
import com.rotalex.videostudio.core.domain.SourceClaimRef
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Live source checker (legacy T40): probes every URL cited by the
 * claim verification reports (`verificacion-*.json`) and classifies
 * link rot — dead sources fail and demote their claims back to
 * doubtful (the T12 report itself is never mutated), anti-bot and
 * network failures are warnings, redirects with a new home are OK
 * with a note.
 */
class LiveSourceChecker(
    private val fetcher: HttpFetcher,
    private val timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS,
) {
    fun classify(code: Int): String {
        val text = code.toString()
        if (DEAD_CODES.any { text.startsWith(it) }) return "dead"
        if (INCONCLUSIVE_CODES.any { text.startsWith(it) }) return "inconclusive"
        return when (code) {
            in 200..299 -> "alive"
            in 300..399 -> "redirects"
            else -> "inconclusive"
        }
    }

    /**
     * Collects source urls → claim refs from the verification
     * report files (both the Kotlin `sources` shape and the legacy
     * `fuentes` shape are read).
     */
    fun collectUrls(reportFiles: List<Path>): Map<String, List<SourceClaimRef>> {
        val urls = LinkedHashMap<String, MutableList<SourceClaimRef>>()
        for (file in reportFiles.sorted()) {
            val root = runCatching {
                Json.parseToJsonElement(Files.readString(file)) as? JsonObject
            }.getOrNull() ?: continue
            val slugFallback = file.fileName.toString().removePrefix("verificacion-").removeSuffix(".json")
            val slug = ((root["slug"]) as? JsonPrimitive)?.contentOrNull ?: slugFallback
            val claims = root["claims"] as? JsonArray ?: continue
            for (claimElement in claims) {
                val claim = claimElement as? JsonObject ?: continue
                val beat = ((claim["beat"]) as? JsonPrimitive)?.contentOrNull ?: ""
                val sources = (claim["sources"] ?: claim["fuentes"]) as? JsonArray ?: continue
                for (sourceElement in sources) {
                    val source = sourceElement as? JsonObject ?: continue
                    val url = ((source["url"]) as? JsonPrimitive)?.contentOrNull
                        ?.trim().orEmpty()
                    if (!url.startsWith("http")) continue
                    urls.getOrPut(url) { mutableListOf() } +=
                        SourceClaimRef(slug = slug, beat = beat)
                }
            }
        }
        return urls.toSortedMap()
    }

    fun check(urls: Map<String, List<SourceClaimRef>>): LiveSourcesReport {
        val findings = mutableListOf<LiveSourceFinding>()
        val results = mutableListOf<LiveSourceResult>()
        for ((url, refs) in urls.entries.sortedBy { it.key }) {
            val (kind, detail) = probe(url)
            results += LiveSourceResult(url = url, kind = kind, detail = detail, claims = refs)
            when (kind) {
                "dead" -> for (ref in refs) {
                    findings += LiveSourceFinding(
                        "FAIL",
                        "V1-fuente-muerta",
                        "${ref.slug}/${ref.beat}: dead source ($detail) -> the claim goes back " +
                            "to DOUBTFUL: ${url.take(90)}",
                    )
                }
                "inconclusive", "no-network" -> findings += LiveSourceFinding(
                    "AVISO",
                    "V2-no-verificada",
                    "${url.take(90)}: $kind ($detail) — retry when the network allows " +
                        "or change source",
                )
            }
        }
        if (urls.isEmpty()) {
            findings += LiveSourceFinding(
                "AVISO",
                "V0-sin-fuentes",
                "no claim has URL sources yet (everything is NO_SOURCE or INTERNAL): " +
                    "the T12 verifier activates this tool when it confirms claims",
            )
        }
        val fails = findings.count { it.severity == "FAIL" }
        return LiveSourcesReport(
            checkedUrls = results.size,
            dead = results.count { it.kind == "dead" },
            alive = results.count { it.kind == "alive" },
            inconclusive = results.count { it.kind == "inconclusive" || it.kind == "no-network" },
            results = results,
            findings = findings,
        )
    }

    private fun probe(url: String): Pair<String, String> = when (val outcome = fetcher.fetch(url, timeoutSeconds)) {
        is FetchOutcome.Responded -> {
            val kind = classify(outcome.code)
            var detail = "HTTP ${outcome.code}"
            if (kind == "redirects" &&
                outcome.finalUrl.trimEnd('/') != url.trimEnd('/')
            ) {
                detail += " -> ${outcome.finalUrl.take(80)}"
            }
            kind to detail
        }
        is FetchOutcome.HttpError -> classify(outcome.code) to "HTTP ${outcome.code}"
        is FetchOutcome.NetworkError -> "no-network" to outcome.message.take(90)
    }

    companion object {
        const val DEFAULT_TIMEOUT_SECONDS = 8
        private val DEAD_CODES = listOf("404", "410")
        private val INCONCLUSIVE_CODES = listOf("403", "429", "999")
    }
}
