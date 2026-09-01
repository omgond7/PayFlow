package com.payflow.ledger.adapter.in.grpc;

import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.ledger.domain.LedgerEntry;
import com.payflow.ledger.domain.LedgerTransaction;
import com.payflow.ledger.usecase.LedgerService;
import com.payflow.ledger.usecase.PostTransactionResult;
import com.payflow.ledger.v1.GetBalanceAtTimeRequest;
import com.payflow.ledger.v1.GetBalanceAtTimeResponse;
import com.payflow.ledger.v1.GetEntriesRequest;
import com.payflow.ledger.v1.GetEntriesResponse;
import com.payflow.ledger.v1.LedgerEntryItem;
import com.payflow.ledger.v1.LedgerServiceGrpc;
import com.payflow.ledger.v1.PostTransactionRequest;
import com.payflow.ledger.v1.PostTransactionResponse;
import com.payflow.ledger.v1.ReverseTransactionRequest;
import com.payflow.ledger.v1.ReverseTransactionResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Inbound gRPC adapter implementing LedgerServiceGrpc service definition.
 * Handles double-entry transaction posting, reversals, entries querying, and point-in-time balance lookups.
 */
@GrpcService
public class LedgerGrpcService extends LedgerServiceGrpc.LedgerServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(LedgerGrpcService.class);

    private final LedgerService ledgerService;

    @Autowired
    public LedgerGrpcService(LedgerService ledgerService) {
        this.ledgerService = Objects.requireNonNull(ledgerService, "ledgerService must not be null");
    }

    @Override
    public void postTransaction(PostTransactionRequest request, StreamObserver<PostTransactionResponse> responseObserver) {
        try {
            UUID paymentId = parseUuid(request.getPaymentId(), "payment_id");
            UUID sourceAccountId = parseUuid(request.getSourceAccountId(), "source_account_id");
            UUID destAccountId = parseUuid(request.getDestAccountId(), "dest_account_id");

            PostTransactionResult result = ledgerService.postTransaction(
                    paymentId,
                    sourceAccountId,
                    destAccountId,
                    request.getAmount(),
                    request.getCurrency(),
                    request.getIdempotencyKey(),
                    request.getDescription()
            );

            LedgerTransaction txn = result.transaction();
            PostTransactionResponse response = PostTransactionResponse.newBuilder()
                    .setTransactionId(txn.getId() != null ? txn.getId().toString() : "")
                    .setPaymentId(txn.getPaymentId() != null ? txn.getPaymentId().toString() : "")
                    .setIdempotencyKey(txn.getIdempotencyKey() != null ? txn.getIdempotencyKey() : "")
                    .setCreatedAt(txn.getCreatedAt() != null ? txn.getCreatedAt().toString() : "")
                    .setIsIdempotentReplay(result.isIdempotentReplay())
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void reverseTransaction(ReverseTransactionRequest request, StreamObserver<ReverseTransactionResponse> responseObserver) {
        try {
            UUID paymentId = (request.getPaymentId() != null && !request.getPaymentId().trim().isEmpty())
                    ? parseUuid(request.getPaymentId(), "payment_id")
                    : null;

            PostTransactionResult result = ledgerService.reverseTransaction(
                    paymentId,
                    request.getIdempotencyKey(),
                    request.getDescription()
            );

            LedgerTransaction txn = result.transaction();
            ReverseTransactionResponse response = ReverseTransactionResponse.newBuilder()
                    .setTransactionId(txn.getId() != null ? txn.getId().toString() : "")
                    .setPaymentId(txn.getPaymentId() != null ? txn.getPaymentId().toString() : "")
                    .setIdempotencyKey(txn.getIdempotencyKey() != null ? txn.getIdempotencyKey() : "")
                    .setCreatedAt(txn.getCreatedAt() != null ? txn.getCreatedAt().toString() : "")
                    .setIsIdempotentReplay(result.isIdempotentReplay())
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void getEntries(GetEntriesRequest request, StreamObserver<GetEntriesResponse> responseObserver) {
        try {
            UUID accountId = parseUuid(request.getAccountId(), "account_id");
            List<LedgerEntry> entries = ledgerService.getEntries(accountId, request.getLimit());

            GetEntriesResponse.Builder responseBuilder = GetEntriesResponse.newBuilder()
                    .setAccountId(accountId.toString());

            for (LedgerEntry entry : entries) {
                responseBuilder.addEntries(LedgerEntryItem.newBuilder()
                        .setId(entry.getId() != null ? entry.getId() : 0L)
                        .setTransactionId(entry.getTransactionId() != null ? entry.getTransactionId().toString() : "")
                        .setAccountId(entry.getAccountId() != null ? entry.getAccountId().toString() : "")
                        .setAmount(entry.getAmount())
                        .setCurrency(entry.getCurrency() != null ? entry.getCurrency() : "INR")
                        .setBalanceAfter(entry.getBalanceAfter())
                        .setCreatedAt(entry.getCreatedAt() != null ? entry.getCreatedAt().toString() : "")
                        .build());
            }

            responseObserver.onNext(responseBuilder.build());
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void getBalanceAtTime(GetBalanceAtTimeRequest request, StreamObserver<GetBalanceAtTimeResponse> responseObserver) {
        try {
            UUID accountId = parseUuid(request.getAccountId(), "account_id");
            Instant at = parseInstant(request.getAt());

            Optional<Long> balanceOpt = ledgerService.getBalanceAtTime(accountId, at);

            GetBalanceAtTimeResponse response = GetBalanceAtTimeResponse.newBuilder()
                    .setAccountId(accountId.toString())
                    .setBalance(balanceOpt.orElse(0L))
                    .setFound(balanceOpt.isPresent())
                    .setAt(at.toString())
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    // --- Helper Parsing & Error Handling ---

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

    private Instant parseInstant(String atString) {
        if (atString == null || atString.trim().isEmpty()) {
            return Instant.now();
        }
        try {
            return Instant.parse(atString.trim());
        } catch (DateTimeParseException e) {
            throw PayFlowException.validation("Invalid ISO-8601 timestamp format: " + atString);
        }
    }

    private void handleError(Throwable ex, StreamObserver<?> responseObserver) {
        if (ex instanceof PayFlowException pex) {
            Status status = mapErrorCodeToGrpcStatus(pex.getCode());
            log.warn("Domain exception in Ledger gRPC handling [code={}]: {}", pex.getCode(), pex.getMessage());
            responseObserver.onError(status.withDescription(pex.getMessage()).withCause(pex).asRuntimeException());
        } else if (ex instanceof IllegalArgumentException iae) {
            log.warn("Illegal argument in Ledger gRPC handling: {}", iae.getMessage());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(iae.getMessage()).withCause(iae).asRuntimeException());
        } else {
            log.error("Internal error in Ledger gRPC handling", ex);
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
