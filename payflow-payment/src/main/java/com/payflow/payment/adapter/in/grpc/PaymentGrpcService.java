package com.payflow.payment.adapter.in.grpc;

import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.usecase.PaymentService;
import com.payflow.payment.v1.CreatePaymentRequest;
import com.payflow.payment.v1.GetPaymentRequest;
import com.payflow.payment.v1.PaymentResponse;
import com.payflow.payment.v1.PaymentServiceGrpc;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Objects;
import java.util.UUID;

/**
 * Inbound gRPC adapter implementing PaymentServiceGrpc.
 * Handles client creation and status query RPCs for payments.
 */
@GrpcService
public class PaymentGrpcService extends PaymentServiceGrpc.PaymentServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(PaymentGrpcService.class);

    private final PaymentService paymentService;

    @Autowired
    public PaymentGrpcService(PaymentService paymentService) {
        this.paymentService = Objects.requireNonNull(paymentService, "paymentService must not be null");
    }

    @Override
    public void createPayment(CreatePaymentRequest request, StreamObserver<PaymentResponse> responseObserver) {
        try {
            UUID sourceAccountId = parseUuid(request.getSourceAccountId(), "source_account_id");
            UUID destAccountId = parseUuid(request.getDestAccountId(), "dest_account_id");

            Payment payment = paymentService.createPayment(
                    request.getIdempotencyKey(),
                    sourceAccountId,
                    destAccountId,
                    request.getAmount(),
                    request.getCurrency(),
                    request.getDescription(),
                    request.getMetadata()
            );

            PaymentResponse response = mapToPaymentResponse(payment);
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void getPayment(GetPaymentRequest request, StreamObserver<PaymentResponse> responseObserver) {
        try {
            UUID paymentId = parseUuid(request.getPaymentId(), "payment_id");
            Payment payment = paymentService.getPayment(paymentId);

            PaymentResponse response = mapToPaymentResponse(payment);
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    // --- Helper Mappings & Error Handling ---

    private UUID parseUuid(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw PayFlowException.validation(fieldName + " must not be empty");
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException e) {
            throw PayFlowException.validation("Invalid UUID format for " + fieldName + ": " + value);
        }
    }

    private PaymentResponse mapToPaymentResponse(Payment payment) {
        return PaymentResponse.newBuilder()
                .setPaymentId(payment.getId() != null ? payment.getId().toString() : "")
                .setIdempotencyKey(payment.getIdempotencyKey() != null ? payment.getIdempotencyKey() : "")
                .setSourceAccountId(payment.getSourceAccountId() != null ? payment.getSourceAccountId().toString() : "")
                .setDestAccountId(payment.getDestAccountId() != null ? payment.getDestAccountId().toString() : "")
                .setAmount(payment.getAmount())
                .setCurrency(payment.getCurrency() != null ? payment.getCurrency() : "INR")
                .setStatus(mapDomainPaymentStatus(payment.getStatus()))
                .setDescription(payment.getDescription() != null ? payment.getDescription() : "")
                .setErrorMessage(payment.getErrorMessage() != null ? payment.getErrorMessage() : "")
                .setCreatedAt(payment.getCreatedAt() != null ? payment.getCreatedAt().toString() : "")
                .setUpdatedAt(payment.getUpdatedAt() != null ? payment.getUpdatedAt().toString() : "")
                .setCompletedAt(payment.getCompletedAt() != null ? payment.getCompletedAt().toString() : "")
                .setVersion(payment.getVersion())
                .build();
    }

    private com.payflow.payment.v1.PaymentStatus mapDomainPaymentStatus(com.payflow.payment.domain.PaymentStatus domainStatus) {
        if (domainStatus == null) {
            return com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_UNSPECIFIED;
        }
        return switch (domainStatus) {
            case CREATED -> com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_CREATED;
            case VALIDATING -> com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_VALIDATING;
            case HOLDING -> com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_HOLDING;
            case DEBITING -> com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_DEBITING;
            case CREDITING -> com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_CREDITING;
            case CONFIRMING -> com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_CONFIRMING;
            case COMPLETED -> com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_COMPLETED;
            case FAILED -> com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_FAILED;
            case COMPENSATING -> com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_COMPENSATING;
            case COMPENSATED -> com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_COMPENSATED;
        };
    }

    private void handleError(Throwable ex, StreamObserver<?> responseObserver) {
        if (ex instanceof PayFlowException pex) {
            Status status = mapErrorCodeToGrpcStatus(pex.getCode());
            log.warn("Domain exception in Payment gRPC handling [code={}]: {}", pex.getCode(), pex.getMessage());
            responseObserver.onError(status.withDescription(pex.getMessage()).withCause(pex).asRuntimeException());
        } else if (ex instanceof IllegalArgumentException iae) {
            log.warn("Illegal argument in Payment gRPC handling: {}", iae.getMessage());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(iae.getMessage()).withCause(iae).asRuntimeException());
        } else {
            log.error("Internal error in Payment gRPC handling", ex);
            responseObserver.onError(Status.INTERNAL.withDescription("Internal server error: " + ex.getMessage()).withCause(ex).asRuntimeException());
        }
    }

    private Status mapErrorCodeToGrpcStatus(ErrorCode code) {
        if (code == null) {
            return Status.INTERNAL;
        }
        return Status.fromCode(code.getGrpcStatus());
    }
}
