package com.payflow.common.error;

import io.grpc.Status;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class PayFlowExceptionTest {

    @Nested
    @DisplayName("Exception Hierarchy and Cause Tests")
    class HierarchyTests {

        @Test
        @DisplayName("PayFlowException extends RuntimeException and preserves message and code")
        void shouldBeAnUncheckedRuntimeException() {
            PayFlowException ex = new PayFlowException(ErrorCode.NOT_FOUND, "resource not found");

            assertThat(ex).isInstanceOf(RuntimeException.class);
            assertThat(ex.getCode()).isEqualTo(ErrorCode.NOT_FOUND);
            assertThat(ex.getMessage()).isEqualTo("resource not found");
            assertThat(ex.getCause()).isNull();
        }

        @Test
        @DisplayName("PayFlowException preserves underlying cause")
        void shouldPreserveUnderlyingCause() {
            IOException rootCause = new IOException("connection refused");
            PayFlowException ex = PayFlowException.internal("failed to connect to database", rootCause);

            assertThat(ex.getCode()).isEqualTo(ErrorCode.INTERNAL_ERROR);
            assertThat(ex.getMessage()).isEqualTo("failed to connect to database");
            assertThat(ex.getCause()).isSameAs(rootCause);
        }
    }

    @Nested
    @DisplayName("isCode Helper Tests")
    class IsCodeHelperTests {

        @Test
        @DisplayName("isCode correctly matches direct PayFlowException code")
        void shouldMatchDirectCode() {
            PayFlowException notFoundEx = PayFlowException.notFound("user not found");

            assertThat(PayFlowException.isCode(notFoundEx, ErrorCode.NOT_FOUND)).isTrue();
            assertThat(PayFlowException.isCode(notFoundEx, ErrorCode.CONFLICT)).isFalse();
            assertThat(PayFlowException.isCode(notFoundEx, ErrorCode.INTERNAL_ERROR)).isFalse();
        }

        @Test
        @DisplayName("isCode traverses cause chains to find matching PayFlowException")
        void shouldMatchNestedCodeInCauseChain() {
            PayFlowException rootEx = PayFlowException.insufficientFunds("balance too low");
            RuntimeException outerEx = new RuntimeException("operation failed", rootEx);

            assertThat(PayFlowException.isCode(outerEx, ErrorCode.INSUFFICIENT_FUNDS)).isTrue();
            assertThat(PayFlowException.isCode(outerEx, ErrorCode.VALIDATION_ERROR)).isFalse();
        }

        @Test
        @DisplayName("isCode handles null gracefully")
        void shouldHandleNullInputs() {
            assertThat(PayFlowException.isCode(null, ErrorCode.NOT_FOUND)).isFalse();
            assertThat(PayFlowException.isCode(PayFlowException.notFound("gone"), null)).isFalse();
            assertThat(PayFlowException.isCode(new IllegalArgumentException("standard error"), ErrorCode.NOT_FOUND)).isFalse();
        }
    }

    @Nested
    @DisplayName("Factory Constructors Tests")
    class FactoryConstructorsTests {

        @Test
        @DisplayName("Shortcut constructors create correct ErrorCode and message")
        void shouldCreateCorrectShortcutExceptions() {
            assertThat(PayFlowException.notFound("account 1").getCode()).isEqualTo(ErrorCode.NOT_FOUND);
            assertThat(PayFlowException.conflict("key exists").getCode()).isEqualTo(ErrorCode.CONFLICT);
            assertThat(PayFlowException.validation("amount > 0").getCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
            assertThat(PayFlowException.internal("db error").getCode()).isEqualTo(ErrorCode.INTERNAL_ERROR);
            assertThat(PayFlowException.unauthorized("invalid token").getCode()).isEqualTo(ErrorCode.UNAUTHORIZED);
            assertThat(PayFlowException.idempotent("already processed").getCode()).isEqualTo(ErrorCode.IDEMPOTENT_REPLAY);
            assertThat(PayFlowException.insufficientFunds("not enough funds").getCode()).isEqualTo(ErrorCode.INSUFFICIENT_FUNDS);
            assertThat(PayFlowException.invalidTransition("CREATED", "COMPLETED").getCode()).isEqualTo(ErrorCode.INVALID_TRANSITION);
        }

        @Test
        @DisplayName("Formatted constructors format message properly")
        void shouldFormatMessagesProperly() {
            PayFlowException notFound = PayFlowException.notFoundf("account %s with ID %d not found", "main", 42);
            assertThat(notFound.getMessage()).isEqualTo("account main with ID 42 not found");
            assertThat(notFound.getCode()).isEqualTo(ErrorCode.NOT_FOUND);

            PayFlowException conflict = PayFlowException.conflictf("key %s already used at %s", "k1", "t1");
            assertThat(conflict.getMessage()).isEqualTo("key k1 already used at t1");
            assertThat(conflict.getCode()).isEqualTo(ErrorCode.CONFLICT);

            PayFlowException validation = PayFlowException.validationf("amount %d must be > %d", -5, 0);
            assertThat(validation.getMessage()).isEqualTo("amount -5 must be > 0");
            assertThat(validation.getCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);

            IOException cause = new IOException("network timeout");
            PayFlowException internal = PayFlowException.internalf(cause, "remote call to %s failed", "ledger");
            assertThat(internal.getMessage()).isEqualTo("remote call to ledger failed");
            assertThat(internal.getCause()).isSameAs(cause);
            assertThat(internal.getCode()).isEqualTo(ErrorCode.INTERNAL_ERROR);
        }

        @Test
        @DisplayName("InvalidTransition constructor produces exact expected message")
        void shouldFormatInvalidTransitionMessage() {
            PayFlowException ex = PayFlowException.invalidTransition("CREATED", "COMPLETED");
            assertThat(ex.getMessage()).isEqualTo("cannot transition from CREATED to COMPLETED");
            assertThat(ex.getCode()).isEqualTo(ErrorCode.INVALID_TRANSITION);
        }
    }

    @Nested
    @DisplayName("ErrorCode Mapping Tests")
    class ErrorCodeMappingTests {

        @Test
        @DisplayName("ErrorCode HTTP and gRPC mappings match specification")
        void shouldMapToCorrectHttpStatusAndGrpcCodes() {
            assertThat(ErrorCode.NOT_FOUND.getHttpStatus()).isEqualTo(404);
            assertThat(ErrorCode.NOT_FOUND.getGrpcStatus()).isEqualTo(Status.Code.NOT_FOUND);

            assertThat(ErrorCode.CONFLICT.getHttpStatus()).isEqualTo(409);
            assertThat(ErrorCode.CONFLICT.getGrpcStatus()).isEqualTo(Status.Code.ALREADY_EXISTS);

            assertThat(ErrorCode.VALIDATION_ERROR.getHttpStatus()).isEqualTo(400);
            assertThat(ErrorCode.VALIDATION_ERROR.getGrpcStatus()).isEqualTo(Status.Code.INVALID_ARGUMENT);

            assertThat(ErrorCode.INTERNAL_ERROR.getHttpStatus()).isEqualTo(500);
            assertThat(ErrorCode.INTERNAL_ERROR.getGrpcStatus()).isEqualTo(Status.Code.INTERNAL);

            assertThat(ErrorCode.UNAUTHORIZED.getHttpStatus()).isEqualTo(401);
            assertThat(ErrorCode.UNAUTHORIZED.getGrpcStatus()).isEqualTo(Status.Code.UNAUTHENTICATED);

            assertThat(ErrorCode.IDEMPOTENT_REPLAY.getHttpStatus()).isEqualTo(200);
            assertThat(ErrorCode.IDEMPOTENT_REPLAY.getGrpcStatus()).isEqualTo(Status.Code.OK);

            assertThat(ErrorCode.INSUFFICIENT_FUNDS.getHttpStatus()).isEqualTo(422);
            assertThat(ErrorCode.INSUFFICIENT_FUNDS.getGrpcStatus()).isEqualTo(Status.Code.FAILED_PRECONDITION);

            assertThat(ErrorCode.INVALID_TRANSITION.getHttpStatus()).isEqualTo(422);
            assertThat(ErrorCode.INVALID_TRANSITION.getGrpcStatus()).isEqualTo(Status.Code.FAILED_PRECONDITION);
        }
    }
}
