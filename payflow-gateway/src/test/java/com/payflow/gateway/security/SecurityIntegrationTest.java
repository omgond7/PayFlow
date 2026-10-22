package com.payflow.gateway.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.gateway.client.AccountGrpcClient;
import com.payflow.gateway.client.LedgerGrpcClient;
import com.payflow.gateway.client.PaymentGrpcClient;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
public class SecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${payflow.jwt.secret}")
    private String jwtSecret;

    @MockBean
    private PaymentGrpcClient paymentGrpcClient;

    @MockBean
    private AccountGrpcClient accountGrpcClient;

    @MockBean
    private LedgerGrpcClient ledgerGrpcClient;

    @MockBean
    private com.payflow.common.kafka.DlqService dlqService;

    @Test
    @DisplayName("Requests without Authorization header to protected API return 401 Unauthorized")
    void testProtectedEndpoint_WithoutToken_Returns401() throws Exception {
        mockMvc.perform(get("/api/v1/payments/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/accounts/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/admin/dlq"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Requests to /actuator/health bypass authentication (answered with a health status, never 401/403)")
    void testActuatorHealth_BypassesAuth() throws Exception {
        // The aggregate status depends on whether Redis and Kafka are reachable, which they are on a
        // developer machine running docker compose but not on a CI runner (503 DOWN). What this test
        // pins down is that the endpoint is public, so assert on that and not on the infrastructure.
        mockMvc.perform(get("/actuator/health"))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    org.junit.jupiter.api.Assertions.assertTrue(status == 200 || status == 503,
                            "Health must be reachable without a token but was HTTP " + status);
                })
                .andExpect(jsonPath("$.status").exists());
    }

    @Test
    @DisplayName("Public endpoint /api/v1/auth/token issues valid JWT token (200 OK)")
    void testAuthTokenEndpoint_GeneratesToken() throws Exception {
        AuthController.TokenRequest request = new AuthController.TokenRequest("test-user", "ROLE_USER");

        mockMvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").exists())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.username").value("test-user"));
    }

    @Test
    @DisplayName("Requests with valid Bearer token pass authentication")
    void testProtectedEndpoint_WithValidToken_Succeeds() throws Exception {
        String token = jwtTokenProvider.generateToken("test-client", "ROLE_USER");
        UUID accountId = UUID.randomUUID();

        com.payflow.account.v1.AccountResponse mockResponse = com.payflow.account.v1.AccountResponse.newBuilder()
                .setAccountId(accountId.toString())
                .setOwnerId(UUID.randomUUID().toString())
                .setBalance(1000L)
                .setAvailableBalance(1000L)
                .setCurrency("INR")
                .setStatus(com.payflow.account.v1.AccountStatus.ACCOUNT_STATUS_ACTIVE)
                .build();

        org.mockito.Mockito.when(accountGrpcClient.getAccount(accountId)).thenReturn(mockResponse);

        mockMvc.perform(get("/api/v1/accounts/" + accountId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(accountId.toString()));
    }

    @Test
    @DisplayName("Requests to /admin/dlq with ROLE_USER return 403 Forbidden")
    void testAdminEndpoint_WithUserRole_Returns403Forbidden() throws Exception {
        String token = jwtTokenProvider.generateToken("regular-user", "ROLE_USER");

        mockMvc.perform(get("/admin/dlq")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("Requests to /admin/dlq with ROLE_ADMIN return 200 OK")
    void testAdminEndpoint_WithAdminRole_Returns200Ok() throws Exception {
        String adminToken = jwtTokenProvider.generateToken("admin-user", "ROLE_ADMIN");
        org.mockito.Mockito.when(dlqService.listUnprocessed(100)).thenReturn(java.util.Collections.emptyList());

        mockMvc.perform(get("/admin/dlq")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Requests with expired JWT token return 401 Unauthorized")
    void testProtectedEndpoint_WithExpiredToken_Returns401() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        String expiredToken = Jwts.builder()
                .issuer(JwtTokenProvider.ISSUER)
                .audience().add(JwtTokenProvider.AUDIENCE).and()
                .subject("test-user")
                .claim("role", "ROLE_USER")
                .issuedAt(new Date(System.currentTimeMillis() - 7200000))
                .expiration(new Date(System.currentTimeMillis() - 3600000))
                .signWith(key)
                .compact();

        mockMvc.perform(get("/api/v1/accounts/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Requests with wrong issuer return 401 Unauthorized")
    void testProtectedEndpoint_WithWrongIssuer_Returns401() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        String wrongIssuerToken = Jwts.builder()
                .issuer("malicious-issuer")
                .audience().add(JwtTokenProvider.AUDIENCE).and()
                .subject("test-user")
                .claim("role", "ROLE_USER")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600000))
                .signWith(key)
                .compact();

        mockMvc.perform(get("/api/v1/accounts/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + wrongIssuerToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Requests with wrong audience return 401 Unauthorized")
    void testProtectedEndpoint_WithWrongAudience_Returns401() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        String wrongAudienceToken = Jwts.builder()
                .issuer(JwtTokenProvider.ISSUER)
                .audience().add("wrong-audience").and()
                .subject("test-user")
                .claim("role", "ROLE_USER")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600000))
                .signWith(key)
                .compact();

        mockMvc.perform(get("/api/v1/accounts/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + wrongAudienceToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Requests with token signed by untrusted key return 401 Unauthorized")
    void testProtectedEndpoint_WithInvalidSignature_Returns401() throws Exception {
        SecretKey attackerKey = Keys.hmacShaKeyFor(
                "attacker-untrusted-key-signing-secret-key-32bytes-min-ok".getBytes(StandardCharsets.UTF_8));
        String forgedToken = Jwts.builder()
                .issuer(JwtTokenProvider.ISSUER)
                .audience().add(JwtTokenProvider.AUDIENCE).and()
                .subject("test-user")
                .claim("role", "ROLE_USER")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600000))
                .signWith(attackerKey)
                .compact();

        mockMvc.perform(get("/api/v1/accounts/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + forgedToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Requests with missing role claim return 401 Unauthorized")
    void testProtectedEndpoint_WithMissingRoleClaim_Returns401() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        String noRoleToken = Jwts.builder()
                .issuer(JwtTokenProvider.ISSUER)
                .audience().add(JwtTokenProvider.AUDIENCE).and()
                .subject("test-user")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600000))
                .signWith(key)
                .compact();

        mockMvc.perform(get("/api/v1/accounts/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + noRoleToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Requests with unexpected or unsupported role claim return 401 Unauthorized")
    void testProtectedEndpoint_WithUnexpectedRoleClaim_Returns401() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        String rogueRoleToken = Jwts.builder()
                .issuer(JwtTokenProvider.ISSUER)
                .audience().add(JwtTokenProvider.AUDIENCE).and()
                .subject("test-user")
                .claim("role", "ROLE_INTRUDER")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600000))
                .signWith(key)
                .compact();

        mockMvc.perform(get("/api/v1/accounts/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + rogueRoleToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/token with unsupported role returns 400 Bad Request")
    void testAuthTokenEndpoint_WithUnsupportedRole_Returns400() throws Exception {
        AuthController.TokenRequest request = new AuthController.TokenRequest("client-1", "ROLE_ROOT");

        mockMvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }
}
