package com.payflow.gateway.error;

import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.gateway.dto.ErrorResponseDto;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class GatewayExceptionHandlerTest {

    private GatewayExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GatewayExceptionHandler();
    }

    @Test
    @DisplayName("StatusRuntimeException NOT_FOUND maps to 404 NOT_FOUND")
    void testHandleStatusRuntimeException_NotFound() {
        StatusRuntimeException ex = new StatusRuntimeException(Status.NOT_FOUND.withDescription("Resource not found"));
        ResponseEntity<ErrorResponseDto> response = handler.handleStatusRuntimeException(ex);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("NOT_FOUND", response.getBody().code());
        assertEquals("Resource not found", response.getBody().message());
    }

    @Test
    @DisplayName("StatusRuntimeException ALREADY_EXISTS maps to 409 CONFLICT")
    void testHandleStatusRuntimeException_AlreadyExists() {
        StatusRuntimeException ex = new StatusRuntimeException(Status.ALREADY_EXISTS.withDescription("Duplicate key"));
        ResponseEntity<ErrorResponseDto> response = handler.handleStatusRuntimeException(ex);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("CONFLICT", response.getBody().code());
    }

    @Test
    @DisplayName("StatusRuntimeException FAILED_PRECONDITION maps to 422 UNPROCESSABLE_ENTITY")
    void testHandleStatusRuntimeException_FailedPrecondition() {
        StatusRuntimeException ex = new StatusRuntimeException(Status.FAILED_PRECONDITION.withDescription("Insufficient funds"));
        ResponseEntity<ErrorResponseDto> response = handler.handleStatusRuntimeException(ex);

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("INSUFFICIENT_FUNDS_OR_PRECONDITION_FAILED", response.getBody().code());
    }

    @Test
    @DisplayName("StatusRuntimeException DEADLINE_EXCEEDED maps to 504 GATEWAY_TIMEOUT")
    void testHandleStatusRuntimeException_DeadlineExceeded() {
        StatusRuntimeException ex = new StatusRuntimeException(Status.DEADLINE_EXCEEDED.withDescription("Timeout"));
        ResponseEntity<ErrorResponseDto> response = handler.handleStatusRuntimeException(ex);

        assertEquals(HttpStatus.GATEWAY_TIMEOUT, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("GATEWAY_TIMEOUT", response.getBody().code());
    }

    @Test
    @DisplayName("PayFlowException maps to its assigned HTTP status")
    void testHandlePayFlowException() {
        PayFlowException ex = new PayFlowException(ErrorCode.INSUFFICIENT_FUNDS, "Account balance too low");
        ResponseEntity<ErrorResponseDto> response = handler.handlePayFlowException(ex);

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("INSUFFICIENT_FUNDS", response.getBody().code());
        assertEquals("Account balance too low", response.getBody().message());
    }
}
