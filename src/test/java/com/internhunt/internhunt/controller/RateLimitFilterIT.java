package com.internhunt.internhunt.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Proves RateLimitFilter is actually wired into the live request path,
 * not just correct as an isolated class (see SlidingWindowRateLimiterTest
 * for the exhaustive logic-level tests).
 *
 * Rate limiting is off by default in test config (see
 * src/test/resources/application.properties) so unrelated integration
 * tests aren't throttled by sharing the test runner's IP — this class
 * turns it back on for itself only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "app.rate-limit.enabled=true")
class RateLimitFilterIT
{
    @Autowired
    private TestRestTemplate rest;

    @Test
    void loginEndpointReturns429AfterExceedingItsLimit()
    {
        // Login is limited to 8 attempts / 15 min per IP (RateLimitFilter).
        // Wrong credentials are fine here — the filter runs before the
        // controller even checks the password, so a 401 vs 429 tells us
        // whether the *filter* fired, independent of auth logic.
        Map<String, Object> badLogin = Map.of(
                "email", "nonexistent-" + UUID.randomUUID() + "@example.com",
                "password", "wrong-password"
        );

        boolean saw429 = false;
        for (int i = 0; i < 12; i++)
        {
            ResponseEntity<String> response = rest.postForEntity("/api/auth/login", badLogin, String.class);
            if (response.getStatusCode().value() == 429)
            {
                saw429 = true;
                break;
            }
            // Every attempt before the limit trips should be a normal
            // auth failure, not a server error — confirms we're actually
            // exercising the real login path each time, not something
            // failing for an unrelated reason.
            assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode(),
                    "expected a normal 401 for bad credentials before the rate limit trips, got: " + response.getBody());
        }

        assertTrue(saw429, "expected a 429 within 12 attempts against an 8-per-window limit");
    }

    @Test
    void differentIpsAreNotAffectedByEachOthersLimit()
    {
        // X-Forwarded-For lets us simulate two distinct client IPs from
        // this one test client (see RateLimitFilter.clientIp()).
        HttpHeaders ipA = new HttpHeaders();
        ipA.set("X-Forwarded-For", "10.0.0.1");
        HttpHeaders ipB = new HttpHeaders();
        ipB.set("X-Forwarded-For", "10.0.0.2");

        Map<String, Object> badLoginA = Map.of("email", "a-" + UUID.randomUUID() + "@example.com", "password", "x");
        Map<String, Object> badLoginB = Map.of("email", "b-" + UUID.randomUUID() + "@example.com", "password", "x");

        // Exhaust ipA's login budget.
        for (int i = 0; i < 8; i++)
        {
            rest.exchange("/api/auth/login", HttpMethod.POST, new HttpEntity<>(badLoginA, ipA), String.class);
        }
        ResponseEntity<String> ipAResponse = rest.exchange(
                "/api/auth/login", HttpMethod.POST, new HttpEntity<>(badLoginA, ipA), String.class);
        assertEquals(429, ipAResponse.getStatusCode().value(), "ipA should be throttled after 8 attempts");

        // ipB should be completely unaffected by ipA's usage.
        ResponseEntity<String> ipBResponse = rest.exchange(
                "/api/auth/login", HttpMethod.POST, new HttpEntity<>(badLoginB, ipB), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, ipBResponse.getStatusCode(),
                "ipB's own budget should be untouched by ipA's requests: " + ipBResponse.getBody());
    }
}
