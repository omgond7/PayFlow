package com.payflow.gateway.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.gateway.client.LedgerGrpcClient;
import com.payflow.gateway.error.GatewayExceptionHandler;
import com.payflow.gateway.security.JwtAuthenticationFilter;
import com.payflow.gateway.security.JwtTokenProvider;
import com.payflow.ledger.v1.GetBalanceAtTimeResponse;
import com.payflow.ledger.v1.GetEntriesResponse;
import com.payflow.ledger.v1.LedgerEntryItem;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LedgerController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GatewayExceptionHandler.class)
public class LedgerControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockBean
    private LedgerGrpcClient ledgerGrpcClient;

    @Test
    @DisplayName("GET /api/v1/ledger/{accountId}/entries returns entries (200)")
    void testGetEntries_Success() throws Exception {
        UUID accountId = UUID.randomUUID();
        UUID txnId = UUID.randomUUID();

        LedgerEntryItem item = LedgerEntryItem.newBuilder()
                .setId(101L)
                .setTransactionId(txnId.toString())
                .setAccountId(accountId.toString())
                .setAmount(-2500L)
                .setCurrency("INR")
                .setBalanceAfter(7500L)
                .setCreatedAt("2026-09-01T10:00:00Z")
                .build();

        GetEntriesResponse mockResponse = GetEntriesResponse.newBuilder()
                .setAccountId(accountId.toString())
                .addEntries(item)
                .build();

        when(ledgerGrpcClient.getEntries(eq(accountId), eq(50))).thenReturn(mockResponse);

        mockMvc.perform(get("/api/v1/ledger/{accountId}/entries", accountId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(accountId.toString()))
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.entries[0].id").value(101))
                .andExpect(jsonPath("$.entries[0].transactionId").value(txnId.toString()))
                .andExpect(jsonPath("$.entries[0].amount").value(-2500))
                .andExpect(jsonPath("$.entries[0].balanceAfter").value(7500));

        verify(ledgerGrpcClient).getEntries(eq(accountId), eq(50));
    }

    @Test
    @DisplayName("GET /api/v1/ledger/{accountId}/balance-at with timestamp returns point-in-time balance (200)")
    void testGetBalanceAtTime_Success() throws Exception {
        UUID accountId = UUID.randomUUID();
        String atTimestamp = "2026-09-01T09:00:00Z";

        GetBalanceAtTimeResponse mockResponse = GetBalanceAtTimeResponse.newBuilder()
                .setAccountId(accountId.toString())
                .setBalance(10000L)
                .setFound(true)
                .setAt(atTimestamp)
                .build();

        when(ledgerGrpcClient.getBalanceAtTime(eq(accountId), eq(atTimestamp))).thenReturn(mockResponse);

        mockMvc.perform(get("/api/v1/ledger/{accountId}/balance-at", accountId)
                        .param("at", atTimestamp))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(accountId.toString()))
                .andExpect(jsonPath("$.balance").value(10000))
                .andExpect(jsonPath("$.found").value(true))
                .andExpect(jsonPath("$.at").value(atTimestamp));

        verify(ledgerGrpcClient).getBalanceAtTime(eq(accountId), eq(atTimestamp));
    }

    @Test
    @DisplayName("GET /api/v1/ledger/{accountId}/entries with downstream error returns translated HTTP status")
    void testGetEntries_DownstreamError_Returns503() throws Exception {
        UUID accountId = UUID.randomUUID();

        when(ledgerGrpcClient.getEntries(any(), anyInt()))
                .thenThrow(new StatusRuntimeException(Status.UNAVAILABLE.withDescription("Ledger service unavailable")));

        mockMvc.perform(get("/api/v1/ledger/{accountId}/entries", accountId))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Ledger service unavailable"));
    }
}
