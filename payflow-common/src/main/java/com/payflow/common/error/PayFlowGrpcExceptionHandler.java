package com.payflow.common.error;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import net.devh.boot.grpc.server.advice.GrpcAdvice;
import net.devh.boot.grpc.server.advice.GrpcExceptionHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Global gRPC exception advice intercepting PayFlow exceptions on gRPC services.
 * Translates PayFlowException to StatusRuntimeException using the associated gRPC status code.
 */
@GrpcAdvice
public class PayFlowGrpcExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(PayFlowGrpcExceptionHandler.class);

    @GrpcExceptionHandler(PayFlowException.class)
    public StatusRuntimeException handlePayFlowException(PayFlowException ex) {
        ErrorCode errorCode = ex.getCode();
        Status status = Status.fromCode(errorCode.getGrpcStatus())
                .withDescription(ex.getMessage())
                .withCause(ex);

        if (errorCode.getGrpcStatus() == Status.Code.INTERNAL || errorCode.getGrpcStatus() == Status.Code.UNKNOWN) {
            log.error("gRPC domain error: code={}, message={}", errorCode, ex.getMessage(), ex);
        } else {
            log.warn("gRPC domain exception: code={}, message={}", errorCode, ex.getMessage());
        }

        return status.asRuntimeException();
    }

    @GrpcExceptionHandler(Exception.class)
    public StatusRuntimeException handleGenericException(Exception ex) {
        log.error("Unhandled unexpected gRPC exception occurred", ex);
        return Status.INTERNAL
                .withDescription("An unexpected internal server error occurred")
                .asRuntimeException();
    }
}
