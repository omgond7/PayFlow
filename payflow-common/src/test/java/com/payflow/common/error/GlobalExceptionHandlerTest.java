package com.payflow.common.error;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
    }

    @Test
    @DisplayName("PayFlowException with NOT_FOUND returns 404 ProblemDetail")
    void shouldHandleNotFoundException() {
        PayFlowException ex = PayFlowException.notFound("Account 123 not found");
        ResponseEntity<ProblemDetail> response = handler.handlePayFlowException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(404);
        assertThat(response.getBody().getTitle()).isEqualTo("NOT_FOUND");
        assertThat(response.getBody().getDetail()).isEqualTo("Account 123 not found");
        assertThat(response.getBody().getProperties()).containsEntry("code", "NOT_FOUND");
        assertThat(response.getBody().getProperties()).containsKey("timestamp");
    }

    @Test
    @DisplayName("PayFlowException with CONFLICT returns 409 ProblemDetail")
    void shouldHandleConflictException() {
        PayFlowException ex = PayFlowException.conflict("Idempotency key duplicate");
        ResponseEntity<ProblemDetail> response = handler.handlePayFlowException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(409);
        assertThat(response.getBody().getTitle()).isEqualTo("CONFLICT");
        assertThat(response.getBody().getDetail()).isEqualTo("Idempotency key duplicate");
        assertThat(response.getBody().getProperties()).containsEntry("code", "CONFLICT");
    }

    @Test
    @DisplayName("PayFlowException with INSUFFICIENT_FUNDS returns 422 ProblemDetail")
    void shouldHandleInsufficientFundsException() {
        PayFlowException ex = PayFlowException.insufficientFunds("Balance below required amount");
        ResponseEntity<ProblemDetail> response = handler.handlePayFlowException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(422);
        assertThat(response.getBody().getTitle()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(response.getBody().getDetail()).isEqualTo("Balance below required amount");
    }

    @Test
    @DisplayName("Generic Exception returns 500 ProblemDetail with generic message")
    void shouldHandleGenericException() {
        Exception ex = new RuntimeException("DB Connection Timeout");
        ResponseEntity<ProblemDetail> response = handler.handleGenericException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(500);
        assertThat(response.getBody().getTitle()).isEqualTo("INTERNAL_ERROR");
        assertThat(response.getBody().getDetail()).isEqualTo("An unexpected internal server error occurred");
        assertThat(response.getBody().getProperties()).containsEntry("code", "INTERNAL_ERROR");
    }
}
