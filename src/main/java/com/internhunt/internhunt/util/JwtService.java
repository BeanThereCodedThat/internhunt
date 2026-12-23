package com.internhunt.internhunt.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * Issues and validates the JWTs used to authenticate the React SPA.
 * Stateless — the token itself (subject = user id) is the session; nothing
 * is stored server-side, so there's no logout/revocation list. Good enough
 * for v1; a real revocation story (e.g. a short-lived access token plus a
 * refresh token, or a denylist) is a reasonable follow-up once this is
 * actually handling paying users.
 */
@Component
public class JwtService
{
    private final SecretKey key;
    private final long expirationMs;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms}") long expirationMs)
    {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String issueToken(Integer userId, String email, String role)
    {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("email", email)
                .claim("role", role)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(key)
                .compact();
    }

    /** Returns the user id encoded in the token, or null if it's missing/invalid/expired. */
    public Integer validateAndGetUserId(String token)
    {
        try
        {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return Integer.valueOf(claims.getSubject());
        }
        catch (JwtException | IllegalArgumentException e)
        {
            return null;
        }
    }

    /** Returns the role claim ("USER"/"ADMIN") from the token, or null if it's missing/invalid/expired. */
    public String validateAndGetRole(String token)
    {
        try
        {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return claims.get("role", String.class);
        }
        catch (JwtException | IllegalArgumentException e)
        {
            return null;
        }
    }
}
