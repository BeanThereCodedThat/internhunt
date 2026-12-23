package com.internhunt.internhunt.config;

import java.time.Duration;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * In-memory sliding-window rate limiter, keyed by an arbitrary string
 * (an IP address, an IP+endpoint combo, whatever the caller wants to
 * throttle independently).
 *
 * Deliberately dependency-free (no bucket4j/resilience4j) — this app
 * already hand-rolls its own JWT and encryption handling rather than
 * pulling in extra libraries for straightforward primitives, and this
 * keeps that pattern rather than introducing a new dependency whose
 * exact version behavior can't be verified without Maven Central access
 * in this environment.
 *
 * KNOWN LIMITATION: state is per-JVM-instance, in memory only. This is
 * fine for a single backend instance (the only deployment topology this
 * app currently has - see docker-compose.yml, one backend container).
 * If this ever runs as multiple replicas behind a load balancer, each
 * instance enforces its own independent limit, so the effective limit
 * becomes (perInstanceLimit * instanceCount) rather than the intended
 * global limit. Fixing that requires a shared store (Redis, typically)
 * — noted as a real gap, not silently glossed over.
 */
public class SlidingWindowRateLimiter
{
    private final int maxRequests;
    private final long windowMillis;
    private final ConcurrentHashMap<String, Deque<Long>> requestLog = new ConcurrentHashMap<>();

    public SlidingWindowRateLimiter(int maxRequests, Duration window)
    {
        this.maxRequests = maxRequests;
        this.windowMillis = window.toMillis();
    }

    /**
     * @return true if the request under this key is allowed (and is now
     *         counted against the window), false if the key has already
     *         hit the limit within the current window.
     */
    public boolean tryAcquire(String key)
    {
        return tryAcquire(key, System.currentTimeMillis());
    }

    // Package-visible overload so tests can control time deterministically
    // instead of sleeping in real time.
    boolean tryAcquire(String key, long now)
    {
        Deque<Long> timestamps = requestLog.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());
        synchronized (timestamps)
        {
            long cutoff = now - windowMillis;
            while (!timestamps.isEmpty() && timestamps.peekFirst() < cutoff)
            {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests)
            {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }

    /**
     * Drops tracking entries for keys with no requests in the current
     * window, so the map doesn't grow forever as new IPs show up over
     * the app's lifetime. Call periodically (see RateLimitFilter /
     * SchedulerConfig) — not required for correctness, only for memory.
     */
    void evictStale(long now)
    {
        long cutoff = now - windowMillis;
        requestLog.entrySet().removeIf(entry -> {
            Deque<Long> timestamps = entry.getValue();
            synchronized (timestamps)
            {
                while (!timestamps.isEmpty() && timestamps.peekFirst() < cutoff)
                {
                    timestamps.pollFirst();
                }
                return timestamps.isEmpty();
            }
        });
    }

    int trackedKeyCount()
    {
        return requestLog.size();
    }
}
