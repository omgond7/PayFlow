package com.payflow.common.grpc;

import com.payflow.account.v1.AccountResponse;
import com.payflow.account.v1.AccountServiceGrpc;
import com.payflow.account.v1.AccountType;
import com.payflow.account.v1.CreateAccountRequest;
import com.payflow.account.v1.DebitAccountRequest;
import com.payflow.account.v1.HoldFundsRequest;
import com.payflow.ledger.v1.GetBalanceAtTimeRequest;
import com.payflow.ledger.v1.GetEntriesRequest;
import com.payflow.ledger.v1.LedgerServiceGrpc;
import com.payflow.ledger.v1.PostTransactionRequest;
import com.payflow.payment.v1.CreatePaymentRequest;
import com.payflow.payment.v1.PaymentResponse;
import com.payflow.payment.v1.PaymentServiceGrpc;
import com.payflow.payment.v1.PaymentStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Verification test ensuring all gRPC service stubs and protobuf message classes
 * are correctly generated and usable across the project.
 */
public class ProtobufGenerationTest {

    @Test
    @DisplayName("Payment gRPC service and messages are correctly generated")
    void testPaymentProtobufGeneration() {
        assertNotNull(PaymentServiceGrpc.SERVICE_NAME);
        assertEquals("payflow.payment.v1.PaymentService", PaymentServiceGrpc.SERVICE_NAME);

        String paymentId = UUID.randomUUID().toString();
        String sourceId = UUID.randomUUID().toString();
        String destId = UUID.randomUUID().toString();

        CreatePaymentRequest request = CreatePaymentRequest.newBuilder()
                .setIdempotencyKey("idem-test-999")
                .setSourceAccountId(sourceId)
                .setDestAccountId(destId)
                .setAmount(10000L)
                .setCurrency("INR")
                .setDescription("Test transfer")
                .setMetadata("{\"client\":\"web\"}")
                .build();

        assertEquals("idem-test-999", request.getIdempotencyKey());
        assertEquals(sourceId, request.getSourceAccountId());
        assertEquals(destId, request.getDestAccountId());
        assertEquals(10000L, request.getAmount());
        assertEquals("INR", request.getCurrency());

        PaymentResponse response = PaymentResponse.newBuilder()
                .setPaymentId(paymentId)
                .setIdempotencyKey("idem-test-999")
                .setSourceAccountId(sourceId)
                .setDestAccountId(destId)
                .setAmount(10000L)
                .setCurrency("INR")
                .setStatus(PaymentStatus.PAYMENT_STATUS_COMPLETED)
                .setCreatedAt("2026-08-31T12:00:00Z")
                .setVersion(1)
                .build();

        assertEquals(paymentId, response.getPaymentId());
        assertEquals(PaymentStatus.PAYMENT_STATUS_COMPLETED, response.getStatus());
        assertEquals(1, response.getVersion());
    }

    @Test
    @DisplayName("Account gRPC service and messages are correctly generated")
    void testAccountProtobufGeneration() {
        assertNotNull(AccountServiceGrpc.SERVICE_NAME);
        assertEquals("payflow.account.v1.AccountService", AccountServiceGrpc.SERVICE_NAME);

        String ownerId = UUID.randomUUID().toString();
        String accountId = UUID.randomUUID().toString();
        String paymentId = UUID.randomUUID().toString();

        CreateAccountRequest createRequest = CreateAccountRequest.newBuilder()
                .setOwnerId(ownerId)
                .setAccountType(AccountType.ACCOUNT_TYPE_USER)
                .setCurrency("INR")
                .setInitialBalance(50000L)
                .build();

        assertEquals(ownerId, createRequest.getOwnerId());
        assertEquals(AccountType.ACCOUNT_TYPE_USER, createRequest.getAccountType());
        assertEquals(50000L, createRequest.getInitialBalance());

        AccountResponse accountResponse = AccountResponse.newBuilder()
                .setAccountId(accountId)
                .setOwnerId(ownerId)
                .setAccountType(AccountType.ACCOUNT_TYPE_USER)
                .setCurrency("INR")
                .setBalance(50000L)
                .setAvailableBalance(45000L)
                .setStatus(com.payflow.account.v1.AccountStatus.ACCOUNT_STATUS_ACTIVE)
                .build();

        assertEquals(accountId, accountResponse.getAccountId());
        assertEquals(45000L, accountResponse.getAvailableBalance());
        assertEquals(com.payflow.account.v1.AccountStatus.ACCOUNT_STATUS_ACTIVE, accountResponse.getStatus());

        HoldFundsRequest holdRequest = HoldFundsRequest.newBuilder()
                .setAccountId(accountId)
                .setPaymentId(paymentId)
                .setAmount(5000L)
                .setCurrency("INR")
                .build();

        assertEquals(accountId, holdRequest.getAccountId());
        assertEquals(5000L, holdRequest.getAmount());

        DebitAccountRequest debitRequest = DebitAccountRequest.newBuilder()
                .setAccountId(accountId)
                .setPaymentId(paymentId)
                .setAmount(5000L)
                .setCurrency("INR")
                .build();

        assertEquals(5000L, debitRequest.getAmount());
    }

    @Test
    @DisplayName("Ledger gRPC service and messages are correctly generated")
    void testLedgerProtobufGeneration() {
        assertNotNull(LedgerServiceGrpc.SERVICE_NAME);
        assertEquals("payflow.ledger.v1.LedgerService", LedgerServiceGrpc.SERVICE_NAME);

        String paymentId = UUID.randomUUID().toString();
        String sourceId = UUID.randomUUID().toString();
        String destId = UUID.randomUUID().toString();

        PostTransactionRequest postRequest = PostTransactionRequest.newBuilder()
                .setPaymentId(paymentId)
                .setSourceAccountId(sourceId)
                .setDestAccountId(destId)
                .setAmount(2500L)
                .setCurrency("INR")
                .setIdempotencyKey("ledger-idem-001")
                .setDescription("Transfer ledger entry")
                .build();

        assertEquals(paymentId, postRequest.getPaymentId());
        assertEquals(2500L, postRequest.getAmount());
        assertEquals("ledger-idem-001", postRequest.getIdempotencyKey());

        GetEntriesRequest entriesRequest = GetEntriesRequest.newBuilder()
                .setAccountId(sourceId)
                .setLimit(20)
                .build();

        assertEquals(sourceId, entriesRequest.getAccountId());
        assertEquals(20, entriesRequest.getLimit());

        GetBalanceAtTimeRequest balanceRequest = GetBalanceAtTimeRequest.newBuilder()
                .setAccountId(sourceId)
                .setAt("2026-08-31T10:00:00Z")
                .build();

        assertEquals("2026-08-31T10:00:00Z", balanceRequest.getAt());
    }
}
