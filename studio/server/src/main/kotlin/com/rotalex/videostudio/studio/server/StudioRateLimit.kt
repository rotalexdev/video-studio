package com.rotalex.videostudio.studio.server

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/**
 * Fixed-window rate-limit policy for the `/api` surface (fix-batch §3.1):
 * a 60-second window with three buckets — per-IP, per-token
 * (SHA-256 hex of the presented token, never the raw value) and
 * failed-auth per IP. A limit of 0 is a configuration error,
 * not "disabled": raising the numbers is the supported tuning
 * knob; there is no off switch.
 */
data class RateLimitConfig(
    val perIpPerMinute: Int = 600,
    val perTokenPerMinute: Int = 1200,
    val failedAuthPerMinute: Int = 30,
    val windowMillis: Long = 60_000,
    val trustProxy: Boolean = false,
) {
    init {
        require(perIpPerMinute >= 1) { "perIpPerMinute must be >= 1: $perIpPerMinute" }
        require(perTokenPerMinute >= 1) { "perTokenPerMinute must be >= 1: $perTokenPerMinute" }
        require(failedAuthPerMinute >= 1) { "failedAuthPerMinute must be >= 1: $failedAuthPerMinute" }
        require(windowMillis >= MIN_WINDOW_MILLIS) { "windowMillis must be >= $MIN_WINDOW_MILLIS: $windowMillis" }
    }

    companion object {
        const val MIN_WINDOW_MILLIS: Long = 1_000
    }
}

/** Outcome of one limiter decision. */
sealed interface RateDecision {
    data object Allowed : RateDecision

    /** Whole seconds until the tripped bucket resets (minimum 1). */
    data class Rejected(
        val retryAfterSeconds: Long,
    ) : RateDecision
}

/**
 * Small own fixed-window limiter (no `ktor-server-rate-limit`
 * dependency): one `(windowStart, count)` counter per key,
 * reset on access once the window has elapsed. Thread-safe
 * under one lock, so [acquire] decisions are atomic under
 * concurrent hits. Memory is bounded: each bucket caps at
 * [MAX_KEYS_PER_BUCKET] keys, expired entries are pruned on
 * access and when the cap is hit, and new keys against a full
 * bucket of unexpired counters are rejected (fail-closed)
 * instead of evicting active counters.
 *
 * Order of checks is owned by the Ktor plugin install in
 * `registerStudioRoutes`; this class only counts.
 */
class StudioRateLimiter(
    private val config: RateLimitConfig = RateLimitConfig(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Counter(
        var windowStart: Long,
        var count: Int,
    )

    private val lock = Any()
    private val perIp = mutableMapOf<String, Counter>()
    private val perToken = mutableMapOf<String, Counter>()
    private val failedAuth = mutableMapOf<String, Counter>()

    fun acquireIp(clientIp: String): RateDecision = acquire(perIp, clientIp, config.perIpPerMinute)

    fun acquireToken(presentedToken: String): RateDecision {
        val key = tokenKey(presentedToken)
        return acquire(perToken, key, config.perTokenPerMinute)
    }

    fun recordFailedAuth(clientIp: String): RateDecision = acquire(failedAuth, clientIp, config.failedAuthPerMinute)

    /** True without consuming budget: is this IP's failed-auth bucket exhausted? */
    fun failedAuthExhausted(clientIp: String): Boolean =
        synchronized(lock) {
            val counter = failedAuth[clientIp]
            counter != null && !expired(counter) && counter.count >= config.failedAuthPerMinute
        }

    /** Test/diagnostic view: current key counts per bucket (hashes only). */
    fun bucketSizes(): Map<String, Int> =
        synchronized(lock) {
            mapOf(
                "ip" to perIp.size,
                "token" to perToken.size,
                "failedAuth" to failedAuth.size,
            )
        }

    /** Test/diagnostic view: keys currently stored per bucket (hashes only). */
    fun keys(): Map<String, Set<String>> =
        synchronized(lock) {
            mapOf("ip" to perIp.keys.toSet(), "token" to perToken.keys.toSet(), "failedAuth" to failedAuth.keys.toSet())
        }

    private fun acquire(
        bucket: MutableMap<String, Counter>,
        key: String,
        limit: Int,
    ): RateDecision =
        synchronized(lock) {
            val now = clock()
            val counter = bucket[key]
            if (counter == null) {
                pruneExpired(bucket, now)
                if (bucket.size >= MAX_KEYS_PER_BUCKET) {
                    return@synchronized RateDecision.Rejected(retryAfter(now, now))
                }
                bucket[key] = Counter(windowStart = now, count = 1)
                RateDecision.Allowed
            } else if (expired(counter, now)) {
                counter.windowStart = now
                counter.count = 1
                RateDecision.Allowed
            } else if (counter.count >= limit) {
                RateDecision.Rejected(retryAfter(counter.windowStart, now))
            } else {
                counter.count++
                RateDecision.Allowed
            }
        }

    private fun expired(
        counter: Counter,
        now: Long = clock(),
    ): Boolean = now - counter.windowStart >= config.windowMillis

    private fun retryAfter(
        windowStart: Long,
        now: Long,
    ): Long {
        val remainingMillis = windowStart + config.windowMillis - now
        val seconds = (remainingMillis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
        return seconds.coerceAtLeast(1)
    }

    private fun pruneExpired(
        bucket: MutableMap<String, Counter>,
        now: Long,
    ) {
        val iterator = bucket.entries.iterator()
        while (iterator.hasNext()) {
            if (expired(iterator.next().value, now)) iterator.remove()
        }
    }

    companion object {
        const val MAX_KEYS_PER_BUCKET: Int = 10_000
        private const val MILLIS_PER_SECOND: Long = 1_000

        /** SHA-256 hex of the presented token; the raw token is never a key. */
        fun tokenKey(presentedToken: String): String {
            val digest =
                MessageDigest
                    .getInstance("SHA-256")
                    .digest(presentedToken.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * Exact exemption rules (fix-batch §3.1): one place, unit-tested.
 * Exempt: `GET /api/health`, `GET /`, `GET /assets/{path...}`
 * (including the i18n route under it), and root bundle files
 * served by the static wildcard (any non-API path). Everything
 * else under `/api/` counts; non-API, non-exempt paths (e.g. an
 * unknown `/other`) are not API traffic and pass uncounted.
 */
internal fun isRateLimitExempt(
    method: String,
    uri: String,
): Boolean {
    val path = uri.substringBefore("?")
    if (method != "GET") return false
    return path == "/api/health" ||
        path == "/" ||
        path.startsWith("/assets/") ||
        !path.startsWith("/api/")
}

/**
 * Client IP for bucketing: the first parseable `X-Forwarded-For`
 * entry when [RateLimitConfig.trustProxy] is on, else the
 * connection remote address. Malformed/absent forwarded headers
 * fall back to the remote address — never a 500. Behind the
 * Cloudflare tunnel without proxy trust the remote address is
 * loopback for everyone, so the per-IP bucket acts as a global
 * bucket and the per-token/failed-auth buckets carry the real
 * protection; that is documented behavior, not a bug.
 */
internal fun clientIpFor(
    call: ApplicationCall,
    trustProxy: Boolean,
): String {
    val remote =
        call.request.local.remoteHost
            .ifBlank { "unknown" }
    val forwarded = if (trustProxy) call.request.headers["X-Forwarded-For"] else null
    val firstParseable =
        forwarded
            ?.split(",")
            ?.firstOrNull { candidate -> isParseableIp(candidate.trim()) }
            ?.trim()
    return firstParseable ?: remote
}

private const val MAX_IP_LENGTH: Int = 45
private const val IPV4_PARTS: Int = 4
private const val IPV4_MAX_OCTET: Int = 255

private fun isParseableIp(value: String): Boolean {
    val ipv4Shaped = value.contains(".")
    val valid =
        if (value.isEmpty() || value.length > MAX_IP_LENGTH) {
            false
        } else if (ipv4Shaped) {
            val parts = value.split(".")
            parts.size == IPV4_PARTS &&
                parts.all { part ->
                    part.isNotEmpty() && part.all { it.isDigit() } && part.toIntOrNull() in 0..IPV4_MAX_OCTET
                }
        } else {
            // IPv6-ish shape (may contain colons, hex groups, dots).
            value.contains(":") &&
                value.all { it.isLetterOrDigit() || it == ':' || it == '.' || it == '%' }
        }
    return valid
}

private val rateLimitJson = Json { encodeDefaults = true }

/**
 * Decision order (fix-batch §3.1): exemption → per-IP bucket →
 * failed-auth accounting wraps the token check → per-token
 * bucket. A presented **valid** token bypasses the failed-auth
 * bucket entirely; a missing or wrong token consumes it, and an
 * exhausted failed-auth budget answers 429 instead of 401.
 * With no configured auth token (embedded/tests), only the
 * per-IP bucket is active.
 */
@Suppress("RedundantSuspendModifier") // called from the suspend pipeline intercept
internal suspend fun decideStudioRateLimit(
    call: ApplicationCall,
    config: RateLimitConfig,
    limiter: StudioRateLimiter,
    authToken: String? = null,
): RateDecision {
    val path =
        call.request.local.uri
            .substringBefore("?")
    val exempt = isRateLimitExempt(call.request.local.method.value, call.request.local.uri)
    val clientIp = clientIpFor(call, config.trustProxy)
    val presented = call.request.headers[STUDIO_TOKEN_HEADER]
    val validToken = authToken != null && presented != null && tokenMatchesShared(authToken, presented)
    val decision =
        when {
            exempt || !path.startsWith("/api/") -> RateDecision.Allowed
            else -> {
                val ipDecision = limiter.acquireIp(clientIp)
                when {
                    ipDecision is RateDecision.Rejected -> ipDecision
                    authToken == null -> RateDecision.Allowed
                    validToken -> limiter.acquireToken(presented.orEmpty())
                    limiter.failedAuthExhausted(clientIp) -> limiter.recordFailedAuth(clientIp)
                    else -> RateDecision.Allowed
                }
            }
        }
    return decision
}

private fun tokenMatchesShared(
    expected: String,
    provided: String?,
): Boolean =
    provided != null &&
        MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            provided.toByteArray(Charsets.UTF_8),
        )

/**
 * Installs the limiter by intercepting the application
 * pipeline before routing, so it runs before every handler
 * (and only once per request: SSE streams count at connect,
 * never per event) and a rejected request never reaches route
 * code. Called from `registerStudioRoutes`; [limiter] is
 * injectable for tests that observe bucket state.
 */
internal fun Application.installStudioRateLimit(
    config: RateLimitConfig,
    authToken: String? = null,
    limiter: StudioRateLimiter? = null,
) {
    val effective = limiter ?: StudioRateLimiter(config)
    intercept(ApplicationCallPipeline.Call) {
        val decision = decideStudioRateLimit(call, config, effective, authToken)
        if (decision is RateDecision.Rejected) {
            call.response.header(HttpHeaders.RetryAfter, decision.retryAfterSeconds.toString())
            call.respondText(
                rateLimitJson.encodeToString(ApiError("rate limit exceeded")),
                ContentType.Application.Json,
                HttpStatusCode.TooManyRequests,
            )
        }
    }
}
