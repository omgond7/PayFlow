package com.payflow.gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.core.env.Environment;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenProviderTest {

    private static final String TEST_SECRET = "payflow-secure-test-signing-secret-key-with-over-256-bits-entropy-1234567890";
    private static final long VALIDITY_MS = 3600000L; // 1 hour

    private JwtTokenProvider provider;
    private SecretKey testKey;

    @BeforeEach
    void setUp() {
        provider = new JwtTokenProvider(TEST_SECRET, VALIDITY_MS);
        testKey = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
    }

    @Nested
    @DisplayName("Token Generation & Claims Verification")
    class GenerationTests {

        @Test
        @DisplayName("generateToken generates valid token with correct header, issuer, audience, subject and role")
        void testGenerateToken_Success() {
            String token = provider.generateToken("user123", "ROLE_USER");
            assertThat(token).isNotBlank();

            assertThat(provider.validateToken(token)).isTrue();
            assertThat(provider.getUsernameFromToken(token)).isEqualTo("user123");
            assertThat(provider.getRoleFromToken(token)).isEqualTo("ROLE_USER");

            Claims claims = provider.getClaims(token);
            assertThat(claims.getIssuer()).isEqualTo(JwtTokenProvider.ISSUER);
            assertThat(claims.getAudience()).contains(JwtTokenProvider.AUDIENCE);
            assertThat(claims.getSubject()).isEqualTo("user123");
            assertThat(claims.get("role")).isEqualTo("ROLE_USER");
            assertThat(claims.getExpiration()).isAfter(new Date());
        }

        @Test
        @DisplayName("generateToken normalizes roles missing the ROLE_ prefix")
        void testGenerateToken_NormalizesRole() {
            String userToken = provider.generateToken("user1", "USER");
            assertThat(provider.getRoleFromToken(userToken)).isEqualTo("ROLE_USER");

            String adminToken = provider.generateToken("admin1", "ADMIN");
            assertThat(provider.getRoleFromToken(adminToken)).isEqualTo("ROLE_ADMIN");

            String serviceToken = provider.generateToken("svc1", "SERVICE");
            assertThat(provider.getRoleFromToken(serviceToken)).isEqualTo("ROLE_SERVICE");
        }

        @Test
        @DisplayName("generateToken throws IllegalArgumentException on null or blank username")
        void testGenerateToken_InvalidUsername_Throws() {
            assertThatThrownBy(() -> provider.generateToken(null, "ROLE_USER"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Username/subject must not be null or blank");

            assertThatThrownBy(() -> provider.generateToken("   ", "ROLE_USER"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Username/subject must not be null or blank");
        }

        @Test
        @DisplayName("generateToken throws IllegalArgumentException on null, blank or unsupported role")
        void testGenerateToken_InvalidRole_Throws() {
            assertThatThrownBy(() -> provider.generateToken("user1", null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Role claim must not be null or blank");

            assertThatThrownBy(() -> provider.generateToken("user1", "   "))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Role claim must not be null or blank");

            assertThatThrownBy(() -> provider.generateToken("user1", "ROLE_SUPERUSER"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Unsupported role");

            assertThatThrownBy(() -> provider.generateToken("user1", "HACKER"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Unsupported role");
        }
    }

    @Nested
    @DisplayName("Token Validation & Security Rejections")
    class ValidationTests {

        @Test
        @DisplayName("validateToken rejects expired token")
        void testValidateToken_ExpiredToken_Rejected() {
            Instant pastTime = Instant.now().minus(2, ChronoUnit.HOURS);
            Instant expiredTime = pastTime.plus(30, ChronoUnit.MINUTES);

            String expiredToken = Jwts.builder()
                    .issuer(JwtTokenProvider.ISSUER)
                    .audience().add(JwtTokenProvider.AUDIENCE).and()
                    .subject("user1")
                    .claim("role", "ROLE_USER")
                    .issuedAt(Date.from(pastTime))
                    .expiration(Date.from(expiredTime))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(expiredToken)).isFalse();
            assertThatThrownBy(() -> provider.getClaims(expiredToken))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("validateToken rejects token signed with an untrusted or different secret key")
        void testValidateToken_InvalidSignature_Rejected() {
            SecretKey differentKey = Keys.hmacShaKeyFor(
                    "completely-different-signing-secret-key-for-attacker-256bit-min".getBytes(StandardCharsets.UTF_8));

            String forgedToken = Jwts.builder()
                    .issuer(JwtTokenProvider.ISSUER)
                    .audience().add(JwtTokenProvider.AUDIENCE).and()
                    .subject("admin")
                    .claim("role", "ROLE_ADMIN")
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(differentKey)
                    .compact();

            assertThat(provider.validateToken(forgedToken)).isFalse();
            assertThatThrownBy(() -> provider.getClaims(forgedToken))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("validateToken rejects token with tampered payload")
        void testValidateToken_TamperedPayload_Rejected() {
            String validToken = provider.generateToken("user1", "ROLE_USER");
            String[] parts = validToken.split("\\.");
            assertThat(parts).hasSize(3);

            // Tamper payload part
            String tamperedToken = parts[0] + ".eyAidXNlciI6ICJhZG1pbiIgfQ." + parts[2];
            assertThat(provider.validateToken(tamperedToken)).isFalse();
        }

        @Test
        @DisplayName("validateToken rejects token with wrong issuer")
        void testValidateToken_WrongIssuer_Rejected() {
            String wrongIssuerToken = Jwts.builder()
                    .issuer("unauthorized-issuer")
                    .audience().add(JwtTokenProvider.AUDIENCE).and()
                    .subject("user1")
                    .claim("role", "ROLE_USER")
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(wrongIssuerToken)).isFalse();
            assertThatThrownBy(() -> provider.getClaims(wrongIssuerToken))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("validateToken rejects token with missing issuer")
        void testValidateToken_MissingIssuer_Rejected() {
            String noIssuerToken = Jwts.builder()
                    .audience().add(JwtTokenProvider.AUDIENCE).and()
                    .subject("user1")
                    .claim("role", "ROLE_USER")
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(noIssuerToken)).isFalse();
        }

        @Test
        @DisplayName("validateToken rejects token with wrong audience")
        void testValidateToken_WrongAudience_Rejected() {
            String wrongAudienceToken = Jwts.builder()
                    .issuer(JwtTokenProvider.ISSUER)
                    .audience().add("wrong-audience").and()
                    .subject("user1")
                    .claim("role", "ROLE_USER")
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(wrongAudienceToken)).isFalse();
            assertThatThrownBy(() -> provider.getClaims(wrongAudienceToken))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("validateToken rejects token with missing audience")
        void testValidateToken_MissingAudience_Rejected() {
            String noAudienceToken = Jwts.builder()
                    .issuer(JwtTokenProvider.ISSUER)
                    .subject("user1")
                    .claim("role", "ROLE_USER")
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(noAudienceToken)).isFalse();
        }

        @Test
        @DisplayName("validateToken rejects token with missing role claim")
        void testValidateToken_MissingRole_Rejected() {
            String noRoleToken = Jwts.builder()
                    .issuer(JwtTokenProvider.ISSUER)
                    .audience().add(JwtTokenProvider.AUDIENCE).and()
                    .subject("user1")
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(noRoleToken)).isFalse();
            assertThatThrownBy(() -> provider.getRoleFromToken(noRoleToken))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("missing, non-string, or blank");
        }

        @Test
        @DisplayName("validateToken rejects token with non-string role claim (e.g. integer or boolean)")
        void testValidateToken_NonStringRole_Rejected() {
            String intRoleToken = Jwts.builder()
                    .issuer(JwtTokenProvider.ISSUER)
                    .audience().add(JwtTokenProvider.AUDIENCE).and()
                    .subject("user1")
                    .claim("role", 12345)
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(intRoleToken)).isFalse();
            assertThatThrownBy(() -> provider.getRoleFromToken(intRoleToken))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("missing, non-string, or blank");
        }

        @Test
        @DisplayName("validateToken rejects token with blank role claim")
        void testValidateToken_BlankRole_Rejected() {
            String blankRoleToken = Jwts.builder()
                    .issuer(JwtTokenProvider.ISSUER)
                    .audience().add(JwtTokenProvider.AUDIENCE).and()
                    .subject("user1")
                    .claim("role", "   ")
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(blankRoleToken)).isFalse();
        }

        @Test
        @DisplayName("validateToken rejects token with unexpected or unauthorized role claim")
        void testValidateToken_UnexpectedRole_Rejected() {
            String evilRoleToken = Jwts.builder()
                    .issuer(JwtTokenProvider.ISSUER)
                    .audience().add(JwtTokenProvider.AUDIENCE).and()
                    .subject("user1")
                    .claim("role", "ROLE_ROOT")
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(evilRoleToken)).isFalse();
            assertThatThrownBy(() -> provider.getRoleFromToken(evilRoleToken))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("not recognized");
        }

        @Test
        @DisplayName("validateToken rejects token with missing or blank subject")
        void testValidateToken_MissingSubject_Rejected() {
            String noSubjectToken = Jwts.builder()
                    .issuer(JwtTokenProvider.ISSUER)
                    .audience().add(JwtTokenProvider.AUDIENCE).and()
                    .claim("role", "ROLE_USER")
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(noSubjectToken)).isFalse();
            assertThatThrownBy(() -> provider.getUsernameFromToken(noSubjectToken))
                    .isInstanceOf(JwtException.class)
                    .hasMessageContaining("subject claim is missing or blank");

            String blankSubjectToken = Jwts.builder()
                    .issuer(JwtTokenProvider.ISSUER)
                    .audience().add(JwtTokenProvider.AUDIENCE).and()
                    .subject("   ")
                    .claim("role", "ROLE_USER")
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + 3600000))
                    .signWith(testKey)
                    .compact();

            assertThat(provider.validateToken(blankSubjectToken)).isFalse();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   ", "not-a-token", "header.payload", "a.b.c.d"})
        @DisplayName("validateToken rejects malformed or non-JWT strings")
        void testValidateToken_MalformedTokens_Rejected(String malformedToken) {
            assertThat(provider.validateToken(malformedToken)).isFalse();
        }

        @Test
        @DisplayName("validateToken rejects null token without throwing exception")
        void testValidateToken_Null_Rejected() {
            assertThat(provider.validateToken(null)).isFalse();
        }
    }

    @Nested
    @DisplayName("Configuration & Startup Validation")
    class ConfigurationValidationTests {

        @Test
        @DisplayName("Fails startup when secret is null")
        void testStartup_NullSecret_Fails() {
            assertThatThrownBy(() -> new JwtTokenProvider(null, VALIDITY_MS, null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Missing or insecure JWT signing secret");
        }

        @Test
        @DisplayName("Fails startup when secret is empty or blank")
        void testStartup_BlankSecret_Fails() {
            assertThatThrownBy(() -> new JwtTokenProvider("   ", VALIDITY_MS, null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Missing or insecure JWT signing secret");
        }

        @Test
        @DisplayName("Fails startup when secret is shorter than 32 characters (256 bits)")
        void testStartup_ShortSecret_Fails() {
            String shortSecret = "too-short-secret-only-24-c";
            assertThat(shortSecret.length()).isLessThan(32);

            assertThatThrownBy(() -> new JwtTokenProvider(shortSecret, VALIDITY_MS, null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("minimum of 32 characters (256 bits) is strictly required");
        }

        @Test
        @DisplayName("Fails startup when production profile detects insecure development secret marker")
        void testStartup_DevSecretInProduction_Fails() {
            Environment prodEnv = Mockito.mock(Environment.class);
            Mockito.when(prodEnv.getActiveProfiles()).thenReturn(new String[]{"production"});

            assertThatThrownBy(() -> new JwtTokenProvider(JwtTokenProvider.DEV_SECRET_MARKER, VALIDITY_MS, prodEnv))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Production-like profile detected ('production'), but a known insecure development or placeholder JWT secret is configured!");
        }

        @Test
        @DisplayName("Fails startup when prod or staging profile detects 'dev-insecure' placeholder secret")
        void testStartup_PlaceholderSecretInStaging_Fails() {
            Environment stagingEnv = Mockito.mock(Environment.class);
            Mockito.when(stagingEnv.getActiveProfiles()).thenReturn(new String[]{"staging"});

            String placeholderSecret = "some-dev-insecure-key-that-is-over-32-chars-long-placeholder";

            assertThatThrownBy(() -> new JwtTokenProvider(placeholderSecret, VALIDITY_MS, stagingEnv))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Production-like profile detected ('staging')");
        }

        @Test
        @DisplayName("Succeeds startup with development secret when 'dev' profile is active")
        void testStartup_DevSecretInDevProfile_Succeeds() {
            Environment devEnv = Mockito.mock(Environment.class);
            Mockito.when(devEnv.getActiveProfiles()).thenReturn(new String[]{"dev"});

            JwtTokenProvider devProvider = new JwtTokenProvider(JwtTokenProvider.DEV_SECRET_MARKER, VALIDITY_MS, devEnv);
            assertThat(devProvider).isNotNull();
            String token = devProvider.generateToken("devUser", "ROLE_USER");
            assertThat(devProvider.validateToken(token)).isTrue();
        }

        @Test
        @DisplayName("Succeeds startup with strong secret in production profile")
        void testStartup_StrongSecretInProduction_Succeeds() {
            Environment prodEnv = Mockito.mock(Environment.class);
            Mockito.when(prodEnv.getActiveProfiles()).thenReturn(new String[]{"prod"});

            String strongSecret = "9a8b7c6d5e4f3a2b1c0d9e8f7a6b5c4d3e2f1a0b9c8d7e6f5a4b3c2d1e0f9a8b"; // 64 hex chars
            JwtTokenProvider prodProvider = new JwtTokenProvider(strongSecret, VALIDITY_MS, prodEnv);
            assertThat(prodProvider).isNotNull();
            String token = prodProvider.generateToken("prodAdmin", "ROLE_ADMIN");
            assertThat(prodProvider.validateToken(token)).isTrue();
        }
    }
}
