package com.payflow.gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Set;

/**
 * Utility component for generating, signing, parsing, and validating JWT tokens using HMAC-SHA256.
 * Enforces strict secret length (>= 256 bits), checks production-profile safety against development secrets,
 * and validates signature, expiry, issuer, audience, and RBAC roles.
 */
@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);

    public static final String ISSUER = "payflow-gateway";
    public static final String AUDIENCE = "payflow-services";
    public static final String DEV_SECRET_MARKER = "payflow-local-dev-insecure-jwt-signing-secret-key-32bytes-min";
    public static final int MIN_SECRET_LENGTH_BYTES = 32; // 256 bits minimum for HMAC-SHA256
    public static final Set<String> ALLOWED_ROLES = Set.of("ROLE_USER", "ROLE_ADMIN", "ROLE_SERVICE");
    private static final Set<String> PRODUCTION_PROFILES = Set.of("prod", "production", "staging");

    private final SecretKey signingKey;
    private final long tokenValidityMs;
    private final JwtParser jwtParser;

    @Autowired
    public JwtTokenProvider(
            @Value("${payflow.jwt.secret:}") String secret,
            @Value("${payflow.jwt.expiration-ms:3600000}") long tokenValidityMs,
            @Autowired(required = false) Environment environment) {

        validateConfiguration(secret, environment);

        this.signingKey = Keys.hmacShaKeyFor(secret.trim().getBytes(StandardCharsets.UTF_8));
        this.tokenValidityMs = tokenValidityMs > 0 ? tokenValidityMs : 3600000L;
        this.jwtParser = Jwts.parser()
                .verifyWith(this.signingKey)
                .requireIssuer(ISSUER)
                .requireAudience(AUDIENCE)
                .build();
    }

    public JwtTokenProvider(String secret, long tokenValidityMs) {
        this(secret, tokenValidityMs, null);
    }

    /**
     * Validates that the secret satisfies entropy/length requirements and is not an insecure
     * development secret when running in production-like profiles.
     */
    private void validateConfiguration(String secret, Environment environment) {
        if (secret == null || secret.trim().length() < MIN_SECRET_LENGTH_BYTES) {
            int currentLength = (secret == null) ? 0 : secret.trim().length();
            throw new IllegalStateException(
                    "Missing or insecure JWT signing secret for 'payflow.jwt.secret' (or PAYFLOW_JWT_SECRET environment variable). " +
                    "A minimum of 32 characters (256 bits) is strictly required for HMAC-SHA256 security. Current length: " + currentLength + ". " +
                    "For local development, activate the 'dev' profile (--spring.profiles.active=dev) or provide PAYFLOW_JWT_SECRET in your environment.");
        }

        boolean isProduction = false;
        String detectedProfile = "default";
        if (environment != null) {
            String[] activeProfiles = environment.getActiveProfiles();
            for (String profile : activeProfiles) {
                if (PRODUCTION_PROFILES.contains(profile.toLowerCase())) {
                    isProduction = true;
                    detectedProfile = profile;
                    break;
                }
            }
        }

        if (isProduction) {
            String trimmedSecret = secret.trim();
            if (DEV_SECRET_MARKER.equals(trimmedSecret)
                    || trimmedSecret.toLowerCase().contains("dev-insecure")
                    || trimmedSecret.toLowerCase().contains("change-me")
                    || trimmedSecret.toLowerCase().contains("password123")
                    || trimmedSecret.toLowerCase().contains("test")) {
                throw new IllegalStateException(
                        "Production-like profile detected ('" + detectedProfile + "'), but a known insecure development or placeholder JWT secret is configured! " +
                        "You must configure a strong, random, production-grade secret via PAYFLOW_JWT_SECRET (e.g. generate using 'openssl rand -hex 32').");
            }
        }
    }

    /**
     * Normalizes and validates a role string, guaranteeing the ROLE_ prefix and checking against allowed roles.
     */
    public static String normalizeAndValidateRole(String rawRole) {
        if (rawRole == null || rawRole.isBlank()) {
            throw new IllegalArgumentException("Role claim must not be null or blank");
        }
        String trimmed = rawRole.trim();
        String role = trimmed.startsWith("ROLE_") ? trimmed : "ROLE_" + trimmed;
        if (!ALLOWED_ROLES.contains(role)) {
            throw new IllegalArgumentException("Unsupported role: '" + rawRole + "'. Allowed roles: " + ALLOWED_ROLES);
        }
        return role;
    }

    /**
     * Generates a signed JWT token for a given user subject and role.
     */
    public String generateToken(String username, String role) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Username/subject must not be null or blank");
        }
        String validatedRole = normalizeAndValidateRole(role);

        Instant now = Instant.now();
        Instant expiry = now.plusMillis(tokenValidityMs);

        return Jwts.builder()
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject(username.trim())
                .claim("role", validatedRole)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(signingKey)
                .compact();
    }

    /**
     * Validates whether a token is correctly signed, not expired, contains valid issuer & audience,
     * non-blank subject, and a valid recognized role.
     */
    public boolean validateToken(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        try {
            Claims claims = jwtParser.parseSignedClaims(token.trim()).getPayload();

            String subject = claims.getSubject();
            if (subject == null || subject.isBlank()) {
                log.debug("JWT validation failed: subject is null or blank");
                return false;
            }

            Object roleClaim = claims.get("role");
            if (!(roleClaim instanceof String roleStr) || roleStr.isBlank()) {
                log.debug("JWT validation failed: role claim is missing, non-string, or blank");
                return false;
            }

            if (!ALLOWED_ROLES.contains(roleStr.trim())) {
                log.debug("JWT validation failed: role '{}' is not an allowed role ({})", roleStr, ALLOWED_ROLES);
                return false;
            }

            return true;
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Invalid JWT token: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Extracts the subject (username) from the validated token.
     */
    public String getUsernameFromToken(String token) {
        Claims claims = getClaims(token);
        String subject = claims.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new JwtException("JWT subject claim is missing or blank");
        }
        return subject.trim();
    }

    /**
     * Extracts the user role from the validated token.
     */
    public String getRoleFromToken(String token) {
        Claims claims = getClaims(token);
        Object roleClaim = claims.get("role");
        if (!(roleClaim instanceof String roleStr) || roleStr.isBlank()) {
            throw new JwtException("JWT role claim is missing, non-string, or blank");
        }
        String trimmedRole = roleStr.trim();
        if (!ALLOWED_ROLES.contains(trimmedRole)) {
            throw new JwtException("JWT role claim '" + trimmedRole + "' is not recognized. Allowed roles: " + ALLOWED_ROLES);
        }
        return trimmedRole;
    }

    /**
     * Extracts all claims from a signed JWT with strict issuer and audience validation.
     */
    public Claims getClaims(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Token must not be null or blank");
        }
        return jwtParser.parseSignedClaims(token.trim()).getPayload();
    }

    public long getTokenValidityMs() {
        return tokenValidityMs;
    }

    public long getTokenValiditySeconds() {
        return tokenValidityMs / 1000L;
    }
}
