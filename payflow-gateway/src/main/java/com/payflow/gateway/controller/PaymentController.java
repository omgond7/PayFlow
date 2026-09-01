package com.payflow.gateway.controller;

import com.payflow.gateway.client.PaymentGrpcClient;
import com.payflow.gateway.dto.CreatePaymentRequestDto;
import com.payflow.gateway.dto.PaymentResponseDto;
import com.payflow.payment.v1.PaymentResponse;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

/**
 * REST Controller exposing payment endpoints to client applications.
 */
@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);

    private final PaymentGrpcClient paymentGrpcClient;

    public PaymentController(PaymentGrpcClient paymentGrpcClient) {
        this.paymentGrpcClient = Objects.requireNonNull(paymentGrpcClient, "paymentGrpcClient must not be null");
    }

    /**
     * Creates a new payment transaction asynchronously via Transactional Outbox and distributed Saga.
     *
     * @param idempotencyKey Optional or client-provided Idempotency-Key HTTP header
     * @param requestDto     Payment request payload
     * @return 201 Created with initial CREATED status payment resource
     */
    @PostMapping
    public ResponseEntity<PaymentResponseDto> createPayment(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreatePaymentRequestDto requestDto) {

        String effectiveKey = (idempotencyKey != null && !idempotencyKey.trim().isEmpty())
                ? idempotencyKey.trim()
                : UUID.randomUUID().toString();

        log.info("Received REST create payment request for idempotencyKey: {}, amount: {} {}",
                effectiveKey, requestDto.amount(), requestDto.currency());

        PaymentResponse response = paymentGrpcClient.createPayment(
                effectiveKey,
                requestDto.sourceAccountId(),
                requestDto.destAccountId(),
                requestDto.amount(),
                requestDto.currency(),
                requestDto.description(),
                requestDto.metadata()
        );

        PaymentResponseDto responseDto = mapToPaymentDto(response);
        return ResponseEntity.status(HttpStatus.CREATED).body(responseDto);
    }

    /**
     * Retrieves the current lifecycle and status of a payment.
     *
     * @param id Payment UUID
     * @return 200 OK with Payment details
     */
    @GetMapping("/{id}")
    public ResponseEntity<PaymentResponseDto> getPayment(@PathVariable("id") UUID id) {
        log.info("Received REST get payment request for id: {}", id);

        PaymentResponse response = paymentGrpcClient.getPayment(id);
        PaymentResponseDto responseDto = mapToPaymentDto(response);
        return ResponseEntity.ok(responseDto);
    }

    private PaymentResponseDto mapToPaymentDto(PaymentResponse proto) {
        UUID paymentUuid = proto.getPaymentId().isEmpty() ? null : UUID.fromString(proto.getPaymentId());
        UUID sourceUuid = proto.getSourceAccountId().isEmpty() ? null : UUID.fromString(proto.getSourceAccountId());
        UUID destUuid = proto.getDestAccountId().isEmpty() ? null : UUID.fromString(proto.getDestAccountId());

        String statusName = proto.getStatus().name();
        if (statusName.startsWith("PAYMENT_STATUS_")) {
            statusName = statusName.substring("PAYMENT_STATUS_".length());
        }

        return new PaymentResponseDto(
                paymentUuid,
                proto.getIdempotencyKey(),
                sourceUuid,
                destUuid,
                proto.getAmount(),
                proto.getCurrency(),
                statusName,
                proto.getDescription(),
                proto.getErrorMessage(),
                proto.getCreatedAt(),
                proto.getUpdatedAt(),
                proto.getCompletedAt(),
                proto.getVersion()
        );
    }
}
