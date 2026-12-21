package com.rotalex.videostudio.studio.server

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

    fun acquireToken(presentedToken: String): RateDecision =
        acquire(perToken, tokenKey(presentedToken), config.perTokenPerMinute)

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
            mapOf("ip" to perIp.size, "token" to perToken.size, "failedAuth" to failedAuth.size)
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
