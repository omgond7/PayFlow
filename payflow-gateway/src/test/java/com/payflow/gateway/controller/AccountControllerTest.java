package com.payflow.gateway.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.account.v1.AccountResponse;
import com.payflow.account.v1.AccountStatus;
import com.payflow.account.v1.AccountType;
import com.payflow.gateway.client.AccountGrpcClient;
import com.payflow.gateway.dto.CreateAccountRequestDto;
import com.payflow.gateway.error.GatewayExceptionHandler;
import com.payflow.gateway.security.JwtAuthenticationFilter;
import com.payflow.gateway.security.JwtTokenProvider;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GatewayExceptionHandler.class)
public class AccountControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockBean
    private AccountGrpcClient accountGrpcClient;

    @Test
    @DisplayName("POST /api/v1/accounts creates account successfully (201)")
    void testCreateAccount_Success() throws Exception {
        UUID accountId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();

        AccountResponse mockResponse = AccountResponse.newBuilder()
                .setAccountId(accountId.toString())
                .setOwnerId(ownerId.toString())
                .setAccountType(AccountType.ACCOUNT_TYPE_USER)
                .setCurrency("INR")
                .setBalance(5000L)
                .setAvailableBalance(5000L)
                .setStatus(AccountStatus.ACCOUNT_STATUS_ACTIVE)
                .setCreatedAt("2026-09-01T10:00:00Z")
                .setUpdatedAt("2026-09-01T10:00:00Z")
                .setVersion(1)
                .build();

        when(accountGrpcClient.createAccount(eq(ownerId), eq("USER"), eq("INR"), eq(5000L)))
                .thenReturn(mockResponse);

        CreateAccountRequestDto requestDto = new CreateAccountRequestDto(
                ownerId, "USER", "INR", 5000L);

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accountId").value(accountId.toString()))
                .andExpect(jsonPath("$.ownerId").value(ownerId.toString()))
                .andExpect(jsonPath("$.accountType").value("USER"))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.balance").value(5000))
                .andExpect(jsonPath("$.availableBalance").value(5000))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.version").value(1));

        verify(accountGrpcClient).createAccount(eq(ownerId), eq("USER"), eq("INR"), eq(5000L));
    }

    @Test
    @DisplayName("POST /api/v1/accounts with conflict returns 409 Conflict")
    void testCreateAccount_Conflict_Returns409() throws Exception {
        UUID ownerId = UUID.randomUUID();

        when(accountGrpcClient.createAccount(any(), any(), any(), anyLong()))
                .thenThrow(new StatusRuntimeException(Status.ALREADY_EXISTS.withDescription("Account already exists for owner and currency")));

        CreateAccountRequestDto requestDto = new CreateAccountRequestDto(
                ownerId, "USER", "INR", 0L);

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.message").value("Account already exists for owner and currency"));
    }

    @Test
    @DisplayName("GET /api/v1/accounts/{id} returns 200 OK")
    void testGetAccount_Success() throws Exception {
        UUID accountId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();

        AccountResponse mockResponse = AccountResponse.newBuilder()
                .setAccountId(accountId.toString())
                .setOwnerId(ownerId.toString())
                .setAccountType(AccountType.ACCOUNT_TYPE_MERCHANT)
                .setCurrency("USD")
                .setBalance(15000L)
                .setAvailableBalance(12000L)
                .setStatus(AccountStatus.ACCOUNT_STATUS_ACTIVE)
                .setVersion(2)
                .build();

        when(accountGrpcClient.getAccount(eq(accountId))).thenReturn(mockResponse);

        mockMvc.perform(get("/api/v1/accounts/{id}", accountId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(accountId.toString()))
                .andExpect(jsonPath("$.accountType").value("MERCHANT"))
                .andExpect(jsonPath("$.balance").value(15000))
                .andExpect(jsonPath("$.availableBalance").value(12000))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("GET /api/v1/accounts/{id} not found returns 404")
    void testGetAccount_NotFound_Returns404() throws Exception {
        UUID accountId = UUID.randomUUID();

        when(accountGrpcClient.getAccount(eq(accountId)))
                .thenThrow(new StatusRuntimeException(Status.NOT_FOUND.withDescription("Account not found: " + accountId)));

        mockMvc.perform(get("/api/v1/accounts/{id}", accountId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Account not found: " + accountId));
    }
}
