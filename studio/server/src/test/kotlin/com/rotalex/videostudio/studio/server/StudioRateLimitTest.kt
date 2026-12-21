package com.rotalex.videostudio.studio.server

import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class StudioRateLimitTest {
    private fun limiter(
        now: () -> Long,
        perIp: Int = 600,
        perToken: Int = 1200,
        failedAuth: Int = 30,
        windowMillis: Long = 60_000,
    ): StudioRateLimiter {
        val config =
            RateLimitConfig(
                perIpPerMinute = perIp,
                perTokenPerMinute = perToken,
                failedAuthPerMinute = failedAuth,
                windowMillis = windowMillis,
            )
        return StudioRateLimiter(config = config, clock = now)
    }

    @Test
    fun `under limit is allowed and limit plus one is rejected with retry-after`() {
        var now = 0L
        val limiter = limiter(now = { now }, perIp = 3)

        repeat(3) {
            assertEquals(RateDecision.Allowed, limiter.acquireIp("10.0.0.1"))
        }
        val rejected = limiter.acquireIp("10.0.0.1") as RateDecision.Rejected
        assertTrue(rejected.retryAfterSeconds in 1..60, "retry-after: ${rejected.retryAfterSeconds}")

        now = 30_000
        val midWindow = limiter.acquireIp("10.0.0.1") as RateDecision.Rejected
        assertEquals(30L, midWindow.retryAfterSeconds)

        // Rejected hits do not extend the window.
        now = 59_999
        assertTrue(limiter.acquireIp("10.0.0.1") is RateDecision.Rejected)
        now = 60_000
        assertEquals(RateDecision.Allowed, limiter.acquireIp("10.0.0.1"))
    }

    @Test
    fun `keys are independent across ips tokens and buckets`() {
        var now = 0L
        val limiter = limiter(now = { now }, perIp = 1, perToken = 1, failedAuth = 1)

        assertEquals(RateDecision.Allowed, limiter.acquireIp("10.0.0.1"))
        assertTrue(limiter.acquireIp("10.0.0.1") is RateDecision.Rejected)
        assertEquals(RateDecision.Allowed, limiter.acquireIp("10.0.0.2"))

        assertEquals(RateDecision.Allowed, limiter.acquireToken("token-a"))
        assertTrue(limiter.acquireToken("token-a") is RateDecision.Rejected)
        assertEquals(RateDecision.Allowed, limiter.acquireToken("token-b"))

        assertEquals(RateDecision.Allowed, limiter.recordFailedAuth("10.0.0.1"))
        assertTrue(limiter.recordFailedAuth("10.0.0.1") is RateDecision.Rejected)
        assertEquals(RateDecision.Allowed, limiter.recordFailedAuth("10.0.0.2"))
    }

    @Test
    fun `raw token never appears as a stored key`() {
        var now = 0L
        val limiter = limiter(now = { now })
        limiter.acquireToken("super-secret-token-value")
        limiter.acquireToken("another-token")

        val tokenKeys = limiter.keys().getValue("token")
        assertEquals(2, tokenKeys.size)
        assertTrue(tokenKeys.all { it.matches(Regex("[0-9a-f]{64}")) }, "keys: $tokenKeys")
        assertTrue("super-secret-token-value" !in tokenKeys)
        assertTrue(StudioRateLimiter.tokenKey("super-secret-token-value") in tokenKeys)
    }

    @Test
    fun `concurrent acquires admit exactly the limit`() {
        var now = 0L
        val limiter = limiter(now = { now }, perIp = 50)
        val admitted = AtomicInteger(0)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(20)
        try {
            val futures =
                (1..200).map {
                    pool.submit {
                        start.await(5, TimeUnit.SECONDS)
                        if (limiter.acquireIp("10.9.9.9") is RateDecision.Allowed) {
                            admitted.incrementAndGet()
                        }
                    }
                }
            start.countDown()
            futures.forEach { it.get(30, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
        assertEquals(50, admitted.get())
    }

    @Test
    fun `key cap rejects new keys fail-closed until expiry prunes`() {
        var now = 0L
        val small = RateLimitConfig(windowMillis = 60_000)
        assertEquals(10_000, StudioRateLimiter.MAX_KEYS_PER_BUCKET)
        val limiter = limiter(now = { now }, perIp = 1_000_000)
        repeat(StudioRateLimiter.MAX_KEYS_PER_BUCKET) { index ->
            assertEquals(RateDecision.Allowed, limiter.acquireIp("10.0.$index.1"))
        }
        assertEquals(
            StudioRateLimiter.MAX_KEYS_PER_BUCKET,
            limiter.bucketSizes().getValue("ip"),
        )
        assertTrue(
            limiter.acquireIp("203.0.113.1") is RateDecision.Rejected,
            "cap full of unexpired keys must reject new keys",
        )
        assertEquals(RateDecision.Allowed, limiter.acquireIp("10.0.0.1"))

        now = 61_000
        assertEquals(RateDecision.Allowed, limiter.acquireIp("203.0.113.1"))
        assertEquals(1, limiter.bucketSizes().getValue("ip"), "expired keys prune on access")
        assertEquals(600, small.perIpPerMinute)
    }

    @Test
    fun `invalid config is rejected`() {
        assertFailsWith<IllegalArgumentException> { RateLimitConfig(perIpPerMinute = 0) }
        assertFailsWith<IllegalArgumentException> { RateLimitConfig(perTokenPerMinute = 0) }
        assertFailsWith<IllegalArgumentException> { RateLimitConfig(failedAuthPerMinute = -1) }
        assertFailsWith<IllegalArgumentException> { RateLimitConfig(windowMillis = 999) }
    }
}
