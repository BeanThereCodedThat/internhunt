package com.internhunt.internhunt.config;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Deterministic tests for SlidingWindowRateLimiter — uses the
 * package-visible tryAcquire(key, now) overload to control time
 * explicitly rather than sleeping in real time.
 */
class SlidingWindowRateLimiterTest
{
    @Test
    void allowsUpToTheLimitThenBlocks()
    {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(3, Duration.ofMinutes(1));
        long now = 1_000_000L;

        assertTrue(limiter.tryAcquire("1.2.3.4", now));
        assertTrue(limiter.tryAcquire("1.2.3.4", now));
        assertTrue(limiter.tryAcquire("1.2.3.4", now));
        assertFalse(limiter.tryAcquire("1.2.3.4", now), "4th request within the window should be blocked");
    }

    @Test
    void differentKeysAreIndependent()
    {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(1, Duration.ofMinutes(1));
        long now = 1_000_000L;

        assertTrue(limiter.tryAcquire("ip-a", now));
        assertFalse(limiter.tryAcquire("ip-a", now));
        // A different key (e.g. a different IP, or IP+endpoint) has its
        // own independent budget.
        assertTrue(limiter.tryAcquire("ip-b", now));
    }

    @Test
    void requestsOutsideTheWindowAreForgotten()
    {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(2, Duration.ofMinutes(1));
        long start = 1_000_000L;
        long windowMillis = Duration.ofMinutes(1).toMillis();

        assertTrue(limiter.tryAcquire("ip", start));
        assertTrue(limiter.tryAcquire("ip", start));
        assertFalse(limiter.tryAcquire("ip", start + 100));

        // Move past the window entirely — old requests should no longer count.
        long later = start + windowMillis + 1;
        assertTrue(limiter.tryAcquire("ip", later));
    }

    @Test
    void slidingWindowExpiresOldestRequestFirst()
    {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(2, Duration.ofSeconds(10));
        long t0 = 1_000_000L;

        assertTrue(limiter.tryAcquire("ip", t0));
        assertTrue(limiter.tryAcquire("ip", t0 + 5_000)); // both within the 10s window so far
        assertFalse(limiter.tryAcquire("ip", t0 + 9_000)); // still full

        // t0's request is now more than 10s old — it should fall out of
        // the window, freeing one slot, while the second request is still
        // within its own 10s window.
        assertTrue(limiter.tryAcquire("ip", t0 + 10_001));
    }

    @Test
    void evictStaleRemovesKeysWithNoRecentActivity()
    {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(5, Duration.ofMinutes(1));
        long now = 1_000_000L;

        limiter.tryAcquire("stale-ip", now);
        assertEquals(1, limiter.trackedKeyCount());

        limiter.evictStale(now + Duration.ofMinutes(2).toMillis());

        assertEquals(0, limiter.trackedKeyCount(), "key with only expired requests should be evicted entirely");
    }
}
