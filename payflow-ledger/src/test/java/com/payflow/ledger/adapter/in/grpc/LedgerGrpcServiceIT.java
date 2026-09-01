package com.payflow.ledger.adapter.in.grpc;

import com.payflow.ledger.domain.LedgerEntry;
import com.payflow.ledger.domain.LedgerTransaction;
import com.payflow.ledger.usecase.LedgerService;
import com.payflow.ledger.usecase.PostTransactionResult;
import com.payflow.ledger.v1.GetBalanceAtTimeRequest;
import com.payflow.ledger.v1.GetBalanceAtTimeResponse;
import com.payflow.ledger.v1.GetEntriesRequest;
import com.payflow.ledger.v1.GetEntriesResponse;
import com.payflow.ledger.v1.LedgerServiceGrpc;
import com.payflow.ledger.v1.PostTransactionRequest;
import com.payflow.ledger.v1.PostTransactionResponse;
import com.payflow.ledger.v1.ReverseTransactionRequest;
import com.payflow.ledger.v1.ReverseTransactionResponse;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class LedgerGrpcServiceIT {

    @Mock
    private LedgerService ledgerService;

    private Server inProcessServer;
    private ManagedChannel inProcessChannel;
    private LedgerServiceGrpc.LedgerServiceBlockingStub blockingStub;

    private UUID paymentId;
    private UUID sourceAccountId;
    private UUID destAccountId;

    @BeforeEach
    void setUp() throws IOException {
        String serverName = InProcessServerBuilder.generateName();
        LedgerGrpcService grpcService = new LedgerGrpcService(ledgerService);

        inProcessServer = InProcessServerBuilder.forName(serverName)
                .directExecutor()
                .addService(grpcService)
                .build()
                .start();

        inProcessChannel = InProcessChannelBuilder.forName(serverName)
                .directExecutor()
                .build();

        blockingStub = LedgerServiceGrpc.newBlockingStub(inProcessChannel);

        paymentId = UUID.randomUUID();
        sourceAccountId = UUID.randomUUID();
        destAccountId = UUID.randomUUID();
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        if (inProcessChannel != null) {
            inProcessChannel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
        if (inProcessServer != null) {
            inProcessServer.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    @DisplayName("gRPC RPC PostTransaction: verifies full serialization and response")
    void testGrpcPostTransaction() {
        UUID txnId = UUID.randomUUID();
        LedgerTransaction txn = new LedgerTransaction(txnId, paymentId, "idem-it-1", "Transfer memo");
        when(ledgerService.postTransaction(eq(paymentId), eq(sourceAccountId), eq(destAccountId), eq(8000L), eq("INR"), eq("idem-it-1"), eq("Transfer memo")))
                .thenReturn(new PostTransactionResult(txn, false));

        PostTransactionRequest request = PostTransactionRequest.newBuilder()
                .setPaymentId(paymentId.toString())
                .setSourceAccountId(sourceAccountId.toString())
                .setDestAccountId(destAccountId.toString())
                .setAmount(8000L)
                .setCurrency("INR")
                .setIdempotencyKey("idem-it-1")
                .setDescription("Transfer memo")
                .build();

        PostTransactionResponse response = blockingStub.postTransaction(request);

        assertNotNull(response);
        assertEquals(txnId.toString(), response.getTransactionId());
        assertEquals("idem-it-1", response.getIdempotencyKey());
        assertFalse(response.getIsIdempotentReplay());
    }

    @Test
    @DisplayName("gRPC RPC ReverseTransaction: verifies reversal response")
    void testGrpcReverseTransaction() {
        UUID revTxnId = UUID.randomUUID();
        LedgerTransaction revTxn = new LedgerTransaction(revTxnId, paymentId, "reverse:orig-it-1", "Reversal memo");
        when(ledgerService.reverseTransaction(eq(paymentId), eq("orig-it-1"), eq("Reversal memo")))
                .thenReturn(new PostTransactionResult(revTxn, false));

        ReverseTransactionRequest request = ReverseTransactionRequest.newBuilder()
                .setPaymentId(paymentId.toString())
                .setIdempotencyKey("orig-it-1")
                .setDescription("Reversal memo")
                .build();

        ReverseTransactionResponse response = blockingStub.reverseTransaction(request);

        assertNotNull(response);
        assertEquals(revTxnId.toString(), response.getTransactionId());
        assertEquals("reverse:orig-it-1", response.getIdempotencyKey());
    }

    @Test
    @DisplayName("gRPC RPC GetEntries: verifies list response")
    void testGrpcGetEntries() {
        LedgerEntry entry = new LedgerEntry(101L, UUID.randomUUID(), sourceAccountId, -3000L, "INR", 7000L, Instant.now());
        when(ledgerService.getEntries(sourceAccountId, 5)).thenReturn(List.of(entry));

        GetEntriesRequest request = GetEntriesRequest.newBuilder()
                .setAccountId(sourceAccountId.toString())
                .setLimit(5)
                .build();

        GetEntriesResponse response = blockingStub.getEntries(request);

        assertNotNull(response);
        assertEquals(sourceAccountId.toString(), response.getAccountId());
        assertEquals(1, response.getEntriesCount());
        assertEquals(-3000L, response.getEntries(0).getAmount());
    }

    @Test
    @DisplayName("gRPC RPC GetBalanceAtTime: verifies historical balance lookup")
    void testGrpcGetBalanceAtTime() {
        Instant at = Instant.now();
        when(ledgerService.getBalanceAtTime(eq(sourceAccountId), any(Instant.class)))
                .thenReturn(Optional.of(9500L));

        GetBalanceAtTimeRequest request = GetBalanceAtTimeRequest.newBuilder()
                .setAccountId(sourceAccountId.toString())
                .setAt(at.toString())
                .build();

        GetBalanceAtTimeResponse response = blockingStub.getBalanceAtTime(request);

        assertNotNull(response);
        assertTrue(response.getFound());
        assertEquals(9500L, response.getBalance());
    }
}
