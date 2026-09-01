package com.payflow.gateway.client;

import com.payflow.payment.v1.CreatePaymentRequest;
import com.payflow.payment.v1.GetPaymentRequest;
import com.payflow.payment.v1.PaymentResponse;
import com.payflow.payment.v1.PaymentServiceGrpc;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Outbound gRPC client connecting API Gateway to Payment Service.
 */
@Service
public class PaymentGrpcClient {

    private static final Logger log = LoggerFactory.getLogger(PaymentGrpcClient.class);
    private static final long GRPC_DEADLINE_SECONDS = 30L;

    @GrpcClient("payment-service")
    private PaymentServiceGrpc.PaymentServiceBlockingStub paymentStub;

    public PaymentGrpcClient() {
    }

    public PaymentGrpcClient(PaymentServiceGrpc.PaymentServiceBlockingStub paymentStub) {
        this.paymentStub = paymentStub;
    }

    /**
     * Proxies payment creation request to Payment gRPC Service.
     */
    public PaymentResponse createPayment(
            String idempotencyKey,
            UUID sourceAccountId,
            UUID destAccountId,
            long amount,
            String currency,
            String description,
            String metadata) {

        log.info("Gateway proxying CreatePayment for idempotency key: {}", idempotencyKey);

        CreatePaymentRequest.Builder builder = CreatePaymentRequest.newBuilder()
                .setIdempotencyKey(idempotencyKey != null ? idempotencyKey : "")
                .setSourceAccountId(sourceAccountId != null ? sourceAccountId.toString() : "")
                .setDestAccountId(destAccountId != null ? destAccountId.toString() : "")
                .setAmount(amount)
                .setCurrency(currency != null ? currency : "INR");

        if (description != null) {
            builder.setDescription(description);
        }
        if (metadata != null) {
            builder.setMetadata(metadata);
        }

        return paymentStub.withDeadlineAfter(GRPC_DEADLINE_SECONDS, TimeUnit.SECONDS)
                .createPayment(builder.build());
    }

    /**
     * Proxies payment retrieval request to Payment gRPC Service.
     */
    public PaymentResponse getPayment(UUID paymentId) {
        log.info("Gateway proxying GetPayment for paymentId: {}", paymentId);

        GetPaymentRequest request = GetPaymentRequest.newBuilder()
                .setPaymentId(paymentId != null ? paymentId.toString() : "")
                .build();

        return paymentStub.withDeadlineAfter(GRPC_DEADLINE_SECONDS, TimeUnit.SECONDS)
                .getPayment(request);
    }
}
