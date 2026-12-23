package com.internhunt.internhunt.config;

import jakarta.annotation.PreDestroy;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Per-IP rate limiting, applied before JWT auth so an attacker pays the
 * cost of being throttled before the app does any real work on their
 * request (see SecurityConfig for filter ordering).
 *
 * Two tiers:
 *   - Auth endpoints (login/register/forgot-password) get a tight,
 *     endpoint-specific limit — these are exactly the endpoints a
 *     brute-force or credential-stuffing attempt would hit, and exactly
 *     the ones this app had zero protection on before this change.
 *   - Everything else gets one generous shared limit per IP, mostly to
 *     stop obvious scripted abuse rather than to shape legitimate traffic.
 *
 * Keyed by IP, not by authenticated user — this runs before JwtAuthFilter
 * so there's no authenticated principal yet to key on. A real production
 * deployment behind a load balancer/reverse proxy needs that proxy to set
 * X-Forwarded-For correctly (or an equivalent), or every request will
 * appear to come from the proxy's single IP and share one limit — see the
 * IP-extraction comment below.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter
{
    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private record Rule(String method, String pathPrefix, SlidingWindowRateLimiter limiter) {}

    // Order matters: checked top to bottom, first match (method + prefix)
    // wins. Numbers are deliberately conservative for a solo/early-stage
    // app — revisit once real traffic patterns exist.
    private final Rule[] rules = new Rule[] {
        new Rule("POST", "/api/auth/login", new SlidingWindowRateLimiter(8, Duration.ofMinutes(15))),
        new Rule("POST", "/api/auth/register", new SlidingWindowRateLimiter(5, Duration.ofHours(1))),
        new Rule("POST", "/api/auth/forgot-password", new SlidingWindowRateLimiter(5, Duration.ofHours(1))),
        new Rule("POST", "/api/auth/resend-verification", new SlidingWindowRateLimiter(5, Duration.ofHours(1))),
        new Rule("POST", "/api/auth/reset-password", new SlidingWindowRateLimiter(10, Duration.ofHours(1))),
        // OTP send is throttled tightly — an unthrottled version of this
        // endpoint is a free SMS-bombing tool (costs the account money per
        // message) and lets someone harass a phone number that isn't even
        // theirs. Verify is throttled against brute-forcing the 6-digit
        // code — 10 attempts per 15 min makes guessing 1-in-1,000,000
        // impractical well before the OTP itself expires.
        new Rule("POST", "/api/auth/phone/send-otp", new SlidingWindowRateLimiter(5, Duration.ofHours(1))),
        new Rule("POST", "/api/auth/phone/verify-otp", new SlidingWindowRateLimiter(10, Duration.ofMinutes(15))),
        // Scam reports go live immediately at `warning` severity with no
        // review step (see ScamReportService.submitUserReport) — the
        // per-user duplicate check stops the same person spamming one
        // company, but this is the defense against spamming many
        // different companies from one IP. Method-scoped to POST
        // specifically — this prefix also matches /check and /search,
        // both high-frequency reads (JobModal calls /check on every job
        // viewed) that must never share this limiter's much smaller budget.
        new Rule("POST", "/api/scam-reports", new SlidingWindowRateLimiter(10, Duration.ofHours(1))),
    };

    private final SlidingWindowRateLimiter generalLimiter = new SlidingWindowRateLimiter(200, Duration.ofMinutes(1));

    // Kill switch. Defaults on. Set app.rate-limit.enabled=false to turn
    // it off entirely — used by the test config so integration tests
    // that legitimately call /api/auth/register or /login many times in
    // a row (all from the same test-runner IP) don't trip production
    // thresholds meant to catch a real attacker, not a test suite.
    @Value("${app.rate-limit.enabled:true}")
    private boolean enabled;

    private final ScheduledExecutorService cleanupExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "rate-limit-cleanup");
        t.setDaemon(true);
        return t;
    });

    public RateLimitFilter()
    {
        // Periodic sweep so the per-IP tracking maps don't grow forever —
        // see SlidingWindowRateLimiter.evictStale(). Not load-bearing for
        // correctness, just keeps long-running memory usage flat.
        cleanupExecutor.scheduleAtFixedRate(() -> {
            long now = System.currentTimeMillis();
            for (Rule rule : rules) rule.limiter().evictStale(now);
            generalLimiter.evictStale(now);
        }, 5, 5, TimeUnit.MINUTES);
    }

    @PreDestroy
    void shutdown()
    {
        // Without this, the scheduled cleanup thread outlives the Spring
        // context — harmless on a clean JVM exit, but shows up as a
        // "started a thread but failed to stop it" warning (and a real
        // leak on repeated redeploys within the same JVM, e.g. servlet
        // container hot-reload) any time the context stops without the
        // whole process exiting, including a failed startup elsewhere in
        // the app that causes Spring to unwind already-created beans.
        cleanupExecutor.shutdownNow();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException
    {
        if (!enabled)
        {
            filterChain.doFilter(request, response);
            return;
        }

        String ip = clientIp(request);
        String path = request.getRequestURI();
        String method = request.getMethod();

        SlidingWindowRateLimiter limiter = generalLimiter;
        String key = ip;
        for (Rule rule : rules)
        {
            if (method.equalsIgnoreCase(rule.method()) && path.startsWith(rule.pathPrefix()))
            {
                limiter = rule.limiter();
                key = ip + ":" + rule.method() + ":" + rule.pathPrefix();
                break;
            }
        }

        if (!limiter.tryAcquire(key))
        {
            log.warn("Rate limit exceeded: ip={} path={}", ip, path);
            response.setStatus(429); // 429 Too Many Requests
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Too many requests. Please try again later.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Prefers X-Forwarded-For (set by a reverse proxy/load balancer) over
     * the raw socket address, since in any real deployment the socket
     * peer is the proxy, not the actual client. Takes the first (leftmost)
     * entry, which is the original client per the standard convention —
     * NOTE: this trusts the header at face value. If this app is ever
     * exposed directly to the internet without a proxy that overwrites
     * (not appends to) incoming X-Forwarded-For, a client could spoof
     * this header to get a fresh rate-limit bucket per request. Fine for
     * the current single-container docker-compose deployment behind
     * nothing; revisit if a reverse proxy/CDN is added in front of it.
     */
    private String clientIp(HttpServletRequest request)
    {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank())
        {
            return forwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
