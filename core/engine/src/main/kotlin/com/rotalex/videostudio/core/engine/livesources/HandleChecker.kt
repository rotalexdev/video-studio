package com.rotalex.videostudio.core.engine.livesources

import com.rotalex.videostudio.core.domain.HandleFinding
import com.rotalex.videostudio.core.domain.HandleReport
import com.rotalex.videostudio.core.domain.HandleResult

/**
 * Handle availability checker (legacy T41): probes every planned
 * bio handle on each platform and classifies conservatively with
 * HTTP evidence. `inconclusive` is never evidence of anything —
 * platforms block bots, so unclear means unclear.
 */
class HandleChecker(
    private val fetcher: HttpFetcher,
    private val timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS,
) {
    fun classify(platform: String, outcome: FetchOutcome): Pair<String, String> = when (outcome) {
        is FetchOutcome.NetworkError ->
            "no-network" to outcome.message.take(120)
        is FetchOutcome.HttpError -> when (outcome.code) {
            404 -> "free-probable" to "HTTP 404 (platform does not know this profile)"
            403, 429, 999 -> "inconclusive" to "HTTP ${outcome.code} (platform anti-bot)"
            else -> "inconclusive" to "HTTP ${outcome.code}"
        }
        is FetchOutcome.Responded -> when {
            outcome.code == 404 ->
                "free-probable" to "HTTP 404 (platform does not know this profile)"
            outcome.code == 200 -> classifyOk(platform, outcome.body)
            else -> "inconclusive" to "HTTP ${outcome.code}"
        }
    }

    private fun classifyOk(platform: String, body: String): Pair<String, String> {
        val pattern = SOFT_404_PATTERNS[platform]
        if (pattern != null && pattern.containsMatchIn(body)) {
            return "free-probable" to "HTTP 200 with \"not available\" page (soft-404)"
        }
        // IG redirects anonymous views to a login wall.
        val lower = body.lowercase()
        if (platform == "instagram" &&
            ("sign up" in lower || "login" in lower.take(2000))
        ) {
            return "inconclusive" to "HTTP 200 with login wall (IG shows nothing without a session)"
        }
        return "taken-probable" to "HTTP 200 with profile content"
    }

    /**
     * Checks every (account, handle) block against every platform.
     * Blank handles fail `H1-sin-handle`; free/taken verdicts warn
     * `H2-libre`/`H3-ocupado`; no results at all warns `H0-sin-bios`.
     */
    fun check(handlesByAccount: Map<String, String>): HandleReport {
        val findings = mutableListOf<HandleFinding>()
        val results = mutableListOf<HandleResult>()
        for ((accountId, rawHandle) in handlesByAccount.entries.sortedBy { it.key }) {
            val handle = rawHandle.trim().trimStart('@')
            if (handle.isEmpty()) {
                findings += HandleFinding(
                    "FAIL",
                    "H1-sin-handle",
                    "$accountId: bio_por_cuenta without handle (doctor D4 also sees it)",
                )
                continue
            }
            for ((platform, template) in PLATFORMS) {
                val url = template.replace("{handle}", handle)
                val (state, evidence) = classify(platform, fetcher.fetch(url, timeoutSeconds))
                results += HandleResult(
                    account = accountId,
                    handle = handle,
                    platform = platform,
                    url = url,
                    state = state,
                    evidence = evidence,
                )
                when (state) {
                    "free-probable" -> findings += HandleFinding(
                        "AVISO",
                        "H2-libre",
                        "$accountId: @$handle looks FREE on $platform ($evidence) — " +
                            "register the real handle and update cuentas.yml",
                    )
                    "taken-probable" -> findings += HandleFinding(
                        "AVISO",
                        "H3-ocupado",
                        "$accountId: @$handle answers as TAKEN on $platform ($evidence) — " +
                            "if yours, register it in cuentas.yml; if not, look for a variant",
                    )
                }
            }
        }
        if (results.isEmpty()) {
            findings += HandleFinding(
                "AVISO",
                "H0-sin-bios",
                "no bio_por_cuenta in cuentas.yml — run bio first",
            )
        }
        return HandleReport(
            accounts = results.map { it.account }.distinct().size,
            queries = results.size,
            taken = results.count { it.state == "taken-probable" },
            free = results.count { it.state == "free-probable" },
            inconclusive = results.count { it.state == "inconclusive" || it.state == "no-network" },
            results = results,
            findings = findings,
        )
    }

    companion object {
        const val DEFAULT_TIMEOUT_SECONDS = 10

        val PLATFORMS = linkedMapOf(
            "tiktok" to "https://www.tiktok.com/@{handle}",
            "instagram" to "https://www.instagram.com/{handle}/",
            "youtube" to "https://www.youtube.com/@{handle}",
        )

        // Soft-404 page patterns served with HTTP 200 (legacy, verbatim
        // modulo the HTML entity spellings the platforms emit).
        val SOFT_404_PATTERNS: Map<String, Regex> = mapOf(
            "instagram" to Regex(
                "Lo sentimos, esta página no está disponible|" +
                    "Sorry, this page isn't available|Page Not Found",
                RegexOption.IGNORE_CASE,
            ),
            "tiktok" to Regex(
                "couldn't find this account|Can't send your message",
                RegexOption.IGNORE_CASE,
            ),
            "youtube" to Regex(
                "This page isn't available|channel does not exist",
                RegexOption.IGNORE_CASE,
            ),
        )
    }
}
