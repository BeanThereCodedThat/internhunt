package com.internhunt.internhunt.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure unit tests for JwtService — no Spring context, no DB. This is the
 * thing every authenticated request in the app trusts, so it gets tested
 * directly rather than only indirectly through controller integration
 * tests.
 */
class JwtServiceTest
{
    private final JwtService jwtService = new JwtService(
            "unit-test-secret-key-at-least-32-bytes-long-1234567890",
            3600000L // 1 hour
    );

    @Test
    void issuedTokenRoundTripsUserIdAndRole()
    {
        String token = jwtService.issueToken(42, "person@example.com", "USER");

        assertEquals(42, jwtService.validateAndGetUserId(token));
        assertEquals("USER", jwtService.validateAndGetRole(token));
    }

    @Test
    void adminRoleRoundTrips()
    {
        String token = jwtService.issueToken(1, "admin@example.com", "ADMIN");

        assertEquals("ADMIN", jwtService.validateAndGetRole(token));
    }

    @Test
    void garbageTokenReturnsNullNotException()
    {
        assertNull(jwtService.validateAndGetUserId("not.a.jwt"));
        assertNull(jwtService.validateAndGetRole("not.a.jwt"));
        assertNull(jwtService.validateAndGetUserId(""));
    }

    @Test
    void tokenSignedWithADifferentKeyIsRejected()
    {
        JwtService otherService = new JwtService(
                "a-completely-different-secret-key-1234567890-abcdef",
                3600000L
        );
        String tokenFromOtherService = otherService.issueToken(7, "x@example.com", "USER");

        // Our service must not trust a token it didn't sign, even though
        // it's structurally a valid, well-formed JWT.
        assertNull(jwtService.validateAndGetUserId(tokenFromOtherService));
    }

    @Test
    void expiredTokenIsRejected() throws InterruptedException
    {
        JwtService shortLivedService = new JwtService(
                "unit-test-secret-key-at-least-32-bytes-long-1234567890",
                1L // 1ms — expires almost immediately
        );
        String token = shortLivedService.issueToken(5, "x@example.com", "USER");
        Thread.sleep(25);

        assertNull(shortLivedService.validateAndGetUserId(token));
    }

    @Test
    void tamperedTokenIsRejected()
    {
        String token = jwtService.issueToken(9, "x@example.com", "USER");
        // Flip a character in the payload segment — signature won't match.
        String[] parts = token.split("\\.");
        String tamperedPayload = (parts[1].charAt(0) == 'a' ? 'b' : 'a') + parts[1].substring(1);
        String tampered = parts[0] + "." + tamperedPayload + "." + parts[2];

        assertNull(jwtService.validateAndGetUserId(tampered));
    }
}
