package com.payflow.gateway.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.gateway.client.AccountGrpcClient;
import com.payflow.gateway.client.LedgerGrpcClient;
import com.payflow.gateway.client.PaymentGrpcClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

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
    @DisplayName("Requests to /actuator/health bypass authentication (200 OK)")
    void testActuatorHealth_BypassesAuth() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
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
}
