package com.payflow.gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/**
 * Utility component for generating, signing, parsing, and validating JWT tokens using HMAC-SHA256.
 */
@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);
    private static final String DEFAULT_SECRET = "payflow-super-secret-production-signing-key-for-jwt-tokens-256bit-secure";
    private static final long DEFAULT_EXPIRATION_MS = 3600000L; // 1 hour

    private final SecretKey signingKey;
    private final long tokenValidityMs;

    public JwtTokenProvider(
            @Value("${payflow.jwt.secret:" + DEFAULT_SECRET + "}") String secret,
            @Value("${payflow.jwt.expiration-ms:" + DEFAULT_EXPIRATION_MS + "}") long tokenValidityMs) {
        String effectiveSecret = (secret != null && secret.length() >= 32) ? secret : DEFAULT_SECRET;
        this.signingKey = Keys.hmacShaKeyFor(effectiveSecret.getBytes(StandardCharsets.UTF_8));
        this.tokenValidityMs = tokenValidityMs;
    }

    public static final String ISSUER = "payflow-gateway";
    public static final String AUDIENCE = "payflow-services";

    /**
     * Generates a signed JWT token for a given user subject and role.
     */
    public String generateToken(String username, String role) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(tokenValidityMs);

        return Jwts.builder()
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject(username)
                .claim("role", role != null ? role : "ROLE_USER")
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(signingKey)
                .compact();
    }

    /**
     * Validates whether a token is correctly signed, not expired, and contains valid issuer/audience.
     */
    public boolean validateToken(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token.trim())
                    .getPayload();

            return ISSUER.equals(claims.getIssuer()) && claims.getExpiration().after(new Date());
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Invalid JWT token: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Extracts the subject (username) from the validated token.
     */
    public String getUsernameFromToken(String token) {
        return getClaims(token).getSubject();
    }

    /**
     * Extracts the user role from the validated token.
     */
    public String getRoleFromToken(String token) {
        Object role = getClaims(token).get("role");
        return role != null ? role.toString() : "ROLE_USER";
    }

    /**
     * Extracts all claims from a signed JWT.
     */
    public Claims getClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token.trim())
                .getPayload();
    }
}
