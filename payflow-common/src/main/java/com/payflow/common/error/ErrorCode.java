package com.payflow.common.error;

import io.grpc.Status;

/**
 * Machine-readable domain error codes across PayFlow microservices.
 * Maps domain errors to standard HTTP status codes and gRPC status codes.
 */
public enum ErrorCode {

    NOT_FOUND(404, Status.Code.NOT_FOUND),
    CONFLICT(409, Status.Code.ALREADY_EXISTS),
    VALIDATION_ERROR(400, Status.Code.INVALID_ARGUMENT),
    INTERNAL_ERROR(500, Status.Code.INTERNAL),
    UNAUTHORIZED(401, Status.Code.UNAUTHENTICATED),
    IDEMPOTENT_REPLAY(200, Status.Code.OK),
    INSUFFICIENT_FUNDS(422, Status.Code.FAILED_PRECONDITION),
    INVALID_TRANSITION(422, Status.Code.FAILED_PRECONDITION);

    private final int httpStatus;
    private final Status.Code grpcStatus;

    ErrorCode(int httpStatus, Status.Code grpcStatus) {
        this.httpStatus = httpStatus;
        this.grpcStatus = grpcStatus;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public Status.Code getGrpcStatus() {
        return grpcStatus;
    }
}
