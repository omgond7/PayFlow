package com.payflow.payment.adapter.out.grpc;

import com.payflow.ledger.v1.LedgerServiceGrpc;
import com.payflow.ledger.v1.PostTransactionRequest;
import com.payflow.ledger.v1.ReverseTransactionRequest;
import com.payflow.payment.port.LedgerServicePort;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Outbound gRPC client connecting Payment Service to Ledger Service.
 * Wrapped with Resilience4j @CircuitBreaker and @Retry for enterprise-grade fault tolerance,
 * and passes native gRPC deadlines to prevent socket hangs and thread starvation.
 */
@Service
public class LedgerServiceGrpcClient implements LedgerServicePort {

    private static final Logger log = LoggerFactory.getLogger(LedgerServiceGrpcClient.class);
    private static final long GRPC_DEADLINE_SECONDS = 30L;

    @GrpcClient("ledger-service")
    private LedgerServiceGrpc.LedgerServiceBlockingStub ledgerStub;

    public LedgerServiceGrpcClient() {
    }

    public LedgerServiceGrpcClient(LedgerServiceGrpc.LedgerServiceBlockingStub ledgerStub) {
        this.ledgerStub = ledgerStub;
    }

    @Override
    @CircuitBreaker(name = "ledgerService")
    @Retry(name = "ledgerService")
    public void postTransaction(UUID paymentId, UUID sourceAccountId, UUID destAccountId,
                                long amount, String currency, String idempotencyKey) {
        log.info("Calling LedgerService.PostTransaction for payment {} with key {}", paymentId, idempotencyKey);
        PostTransactionRequest request = PostTransactionRequest.newBuilder()
                .setPaymentId(paymentId != null ? paymentId.toString() : "")
                .setSourceAccountId(sourceAccountId != null ? sourceAccountId.toString() : "")
                .setDestAccountId(destAccountId != null ? destAccountId.toString() : "")
                .setAmount(amount)
                .setCurrency(currency != null ? currency : "INR")
                .setIdempotencyKey(idempotencyKey != null ? idempotencyKey : "")
                .setDescription("Payment transaction " + paymentId)
                .build();
        ledgerStub.withDeadlineAfter(GRPC_DEADLINE_SECONDS, TimeUnit.SECONDS).postTransaction(request);
    }

    @Override
    @CircuitBreaker(name = "ledgerService")
    @Retry(name = "ledgerService")
    public void reverseTransaction(UUID paymentId, String idempotencyKey) {
        log.info("Calling LedgerService.ReverseTransaction for payment {} with original key {}", paymentId, idempotencyKey);
        ReverseTransactionRequest request = ReverseTransactionRequest.newBuilder()
                .setPaymentId(paymentId != null ? paymentId.toString() : "")
                .setIdempotencyKey(idempotencyKey != null ? idempotencyKey : "")
                .setDescription("Payment reversal " + paymentId)
                .build();
        ledgerStub.withDeadlineAfter(GRPC_DEADLINE_SECONDS, TimeUnit.SECONDS).reverseTransaction(request);
    }
}

