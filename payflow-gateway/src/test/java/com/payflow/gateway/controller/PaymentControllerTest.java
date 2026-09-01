package com.payflow.gateway.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.gateway.client.PaymentGrpcClient;
import com.payflow.gateway.dto.CreatePaymentRequestDto;
import com.payflow.gateway.error.GatewayExceptionHandler;
import com.payflow.gateway.security.JwtAuthenticationFilter;
import com.payflow.gateway.security.JwtTokenProvider;
import com.payflow.payment.v1.PaymentResponse;
import com.payflow.payment.v1.PaymentStatus;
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

@WebMvcTest(PaymentController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GatewayExceptionHandler.class)
public class PaymentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockBean
    private PaymentGrpcClient paymentGrpcClient;

    @Test
    @DisplayName("POST /api/v1/payments with Idempotency-Key header creates payment successfully (201)")
    void testCreatePayment_WithHeader_Success() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID destId = UUID.randomUUID();
        String idempotencyKey = "client-key-12345";

        PaymentResponse mockResponse = PaymentResponse.newBuilder()
                .setPaymentId(paymentId.toString())
                .setIdempotencyKey(idempotencyKey)
                .setSourceAccountId(sourceId.toString())
                .setDestAccountId(destId.toString())
                .setAmount(1000L)
                .setCurrency("INR")
                .setStatus(PaymentStatus.PAYMENT_STATUS_CREATED)
                .setDescription("Test Payment")
                .setCreatedAt("2026-09-01T10:00:00Z")
                .setUpdatedAt("2026-09-01T10:00:00Z")
                .setVersion(1)
                .build();

        when(paymentGrpcClient.createPayment(
                eq(idempotencyKey), eq(sourceId), eq(destId), eq(1000L), eq("INR"), eq("Test Payment"), eq(null)))
                .thenReturn(mockResponse);

        CreatePaymentRequestDto requestDto = new CreatePaymentRequestDto(
                sourceId, destId, 1000L, "INR", "Test Payment", null);

        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentId").value(paymentId.toString()))
                .andExpect(jsonPath("$.idempotencyKey").value(idempotencyKey))
                .andExpect(jsonPath("$.sourceAccountId").value(sourceId.toString()))
                .andExpect(jsonPath("$.destAccountId").value(destId.toString()))
                .andExpect(jsonPath("$.amount").value(1000))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.version").value(1));

        verify(paymentGrpcClient).createPayment(
                eq(idempotencyKey), eq(sourceId), eq(destId), eq(1000L), eq("INR"), eq("Test Payment"), eq(null));
    }

    @Test
    @DisplayName("POST /api/v1/payments without Idempotency-Key header auto-generates key (201)")
    void testCreatePayment_WithoutHeader_AutoGeneratesKey() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID destId = UUID.randomUUID();

        PaymentResponse mockResponse = PaymentResponse.newBuilder()
                .setPaymentId(paymentId.toString())
                .setIdempotencyKey("auto-generated-key")
                .setSourceAccountId(sourceId.toString())
                .setDestAccountId(destId.toString())
                .setAmount(500L)
                .setCurrency("INR")
                .setStatus(PaymentStatus.PAYMENT_STATUS_CREATED)
                .build();

        when(paymentGrpcClient.createPayment(anyString(), eq(sourceId), eq(destId), eq(500L), eq("INR"), any(), any()))
                .thenReturn(mockResponse);

        CreatePaymentRequestDto requestDto = new CreatePaymentRequestDto(
                sourceId, destId, 500L, "INR", null, null);

        mockMvc.perform(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentId").value(paymentId.toString()))
                .andExpect(jsonPath("$.status").value("CREATED"));
    }

    @Test
    @DisplayName("POST /api/v1/payments with invalid input returns 400 Bad Request")
    void testCreatePayment_ValidationFailure_Returns400() throws Exception {
        CreatePaymentRequestDto invalidDto = new CreatePaymentRequestDto(
                null, null, -100L, "INVALID_CURRENCY", null, null);

        mockMvc.perform(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidDto)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.sourceAccountId").exists())
                .andExpect(jsonPath("$.details.destAccountId").exists())
                .andExpect(jsonPath("$.details.amount").exists());
    }

    @Test
    @DisplayName("POST /api/v1/payments with gRPC FAILED_PRECONDITION returns 422 Unprocessable Entity")
    void testCreatePayment_InsufficientFunds_Returns422() throws Exception {
        UUID sourceId = UUID.randomUUID();
        UUID destId = UUID.randomUUID();

        when(paymentGrpcClient.createPayment(anyString(), any(), any(), anyLong(), anyString(), any(), any()))
                .thenThrow(new StatusRuntimeException(Status.FAILED_PRECONDITION.withDescription("Insufficient available balance")));

        CreatePaymentRequestDto requestDto = new CreatePaymentRequestDto(
                sourceId, destId, 50000L, "INR", "Large transfer", null);

        mockMvc.perform(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS_OR_PRECONDITION_FAILED"))
                .andExpect(jsonPath("$.message").value("Insufficient available balance"));
    }

    @Test
    @DisplayName("GET /api/v1/payments/{id} returns 200 OK with payment details")
    void testGetPayment_Success() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID destId = UUID.randomUUID();

        PaymentResponse mockResponse = PaymentResponse.newBuilder()
                .setPaymentId(paymentId.toString())
                .setIdempotencyKey("test-key")
                .setSourceAccountId(sourceId.toString())
                .setDestAccountId(destId.toString())
                .setAmount(2000L)
                .setCurrency("INR")
                .setStatus(PaymentStatus.PAYMENT_STATUS_COMPLETED)
                .setCompletedAt("2026-09-01T10:05:00Z")
                .setVersion(5)
                .build();

        when(paymentGrpcClient.getPayment(eq(paymentId))).thenReturn(mockResponse);

        mockMvc.perform(get("/api/v1/payments/{id}", paymentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value(paymentId.toString()))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.completedAt").value("2026-09-01T10:05:00Z"))
                .andExpect(jsonPath("$.version").value(5));
    }

    @Test
    @DisplayName("GET /api/v1/payments/{id} not found returns 404")
    void testGetPayment_NotFound_Returns404() throws Exception {
        UUID paymentId = UUID.randomUUID();

        when(paymentGrpcClient.getPayment(eq(paymentId)))
                .thenThrow(new StatusRuntimeException(Status.NOT_FOUND.withDescription("Payment not found for id: " + paymentId)));

        mockMvc.perform(get("/api/v1/payments/{id}", paymentId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Payment not found for id: " + paymentId));
    }
}
