package com.payflow.common.error;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PayFlowGrpcExceptionHandlerTest {

    private PayFlowGrpcExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new PayFlowGrpcExceptionHandler();
    }

    @Test
    @DisplayName("PayFlowException maps to StatusRuntimeException with matching gRPC code and description")
    void shouldHandlePayFlowException() {
        PayFlowException ex = PayFlowException.notFound("Account 123 not found");
        StatusRuntimeException response = handler.handlePayFlowException(ex);

        assertThat(response.getStatus().getCode()).isEqualTo(Status.Code.NOT_FOUND);
        assertThat(response.getStatus().getDescription()).isEqualTo("Account 123 not found");
    }

    @Test
    @DisplayName("PayFlowException with CONFLICT maps to ALREADY_EXISTS")
    void shouldHandleConflictException() {
        PayFlowException ex = PayFlowException.conflict("Idempotency conflict");
        StatusRuntimeException response = handler.handlePayFlowException(ex);

        assertThat(response.getStatus().getCode()).isEqualTo(Status.Code.ALREADY_EXISTS);
        assertThat(response.getStatus().getDescription()).isEqualTo("Idempotency conflict");
    }

    @Test
    @DisplayName("Generic Exception maps to INTERNAL gRPC status")
    void shouldHandleGenericException() {
        Exception ex = new RuntimeException("DB Connection Timeout");
        StatusRuntimeException response = handler.handleGenericException(ex);

        assertThat(response.getStatus().getCode()).isEqualTo(Status.Code.INTERNAL);
        assertThat(response.getStatus().getDescription()).isEqualTo("An unexpected internal server error occurred");
    }
}
