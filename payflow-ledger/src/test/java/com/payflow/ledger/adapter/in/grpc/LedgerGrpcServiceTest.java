package com.payflow.ledger.adapter.in.grpc;

import com.payflow.common.error.PayFlowException;
import com.payflow.ledger.domain.LedgerEntry;
import com.payflow.ledger.domain.LedgerTransaction;
import com.payflow.ledger.usecase.LedgerService;
import com.payflow.ledger.usecase.PostTransactionResult;
import com.payflow.ledger.v1.GetBalanceAtTimeRequest;
import com.payflow.ledger.v1.GetBalanceAtTimeResponse;
import com.payflow.ledger.v1.GetEntriesRequest;
import com.payflow.ledger.v1.GetEntriesResponse;
import com.payflow.ledger.v1.PostTransactionRequest;
import com.payflow.ledger.v1.PostTransactionResponse;
import com.payflow.ledger.v1.ReverseTransactionRequest;
import com.payflow.ledger.v1.ReverseTransactionResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class LedgerGrpcServiceTest {

    @Mock
    private LedgerService ledgerService;

    @Mock
    private StreamObserver<PostTransactionResponse> postTxnObserver;

    @Mock
    private StreamObserver<ReverseTransactionResponse> reverseTxnObserver;

    @Mock
    private StreamObserver<GetEntriesResponse> getEntriesObserver;

    @Mock
    private StreamObserver<GetBalanceAtTimeResponse> getBalanceObserver;

    private LedgerGrpcService grpcService;

    private UUID paymentId;
    private UUID sourceAccountId;
    private UUID destAccountId;

    @BeforeEach
    void setUp() {
        grpcService = new LedgerGrpcService(ledgerService);
        paymentId = UUID.randomUUID();
        sourceAccountId = UUID.randomUUID();
        destAccountId = UUID.randomUUID();
    }

    @Test
    @DisplayName("postTransaction: successfully returns PostTransactionResponse")
    void testPostTransaction_Success() {
        UUID txnId = UUID.randomUUID();
        LedgerTransaction txn = new LedgerTransaction(txnId, paymentId, "idem-100", "Transfer");
        when(ledgerService.postTransaction(eq(paymentId), eq(sourceAccountId), eq(destAccountId), eq(5000L), eq("INR"), eq("idem-100"), eq("Transfer")))
                .thenReturn(new PostTransactionResult(txn, false));

        PostTransactionRequest request = PostTransactionRequest.newBuilder()
                .setPaymentId(paymentId.toString())
                .setSourceAccountId(sourceAccountId.toString())
                .setDestAccountId(destAccountId.toString())
                .setAmount(5000L)
                .setCurrency("INR")
                .setIdempotencyKey("idem-100")
                .setDescription("Transfer")
                .build();

        grpcService.postTransaction(request, postTxnObserver);

        ArgumentCaptor<PostTransactionResponse> captor = ArgumentCaptor.forClass(PostTransactionResponse.class);
        verify(postTxnObserver).onNext(captor.capture());
        verify(postTxnObserver).onCompleted();

        PostTransactionResponse response = captor.getValue();
        assertEquals(txnId.toString(), response.getTransactionId());
        assertEquals("idem-100", response.getIdempotencyKey());
        assertFalse(response.getIsIdempotentReplay());
    }

    @Test
    @DisplayName("postTransaction: invalid UUID maps to INVALID_ARGUMENT")
    void testPostTransaction_InvalidUuid() {
        PostTransactionRequest request = PostTransactionRequest.newBuilder()
                .setPaymentId("not-a-uuid")
                .setSourceAccountId(sourceAccountId.toString())
                .setDestAccountId(destAccountId.toString())
                .setAmount(5000L)
                .setCurrency("INR")
                .setIdempotencyKey("idem-100")
                .build();

        grpcService.postTransaction(request, postTxnObserver);

        ArgumentCaptor<Throwable> errorCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(postTxnObserver).onError(errorCaptor.capture());

        assertTrue(errorCaptor.getValue() instanceof StatusRuntimeException);
        StatusRuntimeException srvEx = (StatusRuntimeException) errorCaptor.getValue();
        assertEquals(Status.Code.INVALID_ARGUMENT, srvEx.getStatus().getCode());
    }

    @Test
    @DisplayName("reverseTransaction: successfully returns ReverseTransactionResponse")
    void testReverseTransaction_Success() {
        UUID reversalTxnId = UUID.randomUUID();
        LedgerTransaction reversalTxn = new LedgerTransaction(reversalTxnId, paymentId, "reverse:orig-1", "Compensation");
        when(ledgerService.reverseTransaction(eq(paymentId), eq("orig-1"), eq("Compensation")))
                .thenReturn(new PostTransactionResult(reversalTxn, false));

        ReverseTransactionRequest request = ReverseTransactionRequest.newBuilder()
                .setPaymentId(paymentId.toString())
                .setIdempotencyKey("orig-1")
                .setDescription("Compensation")
                .build();

        grpcService.reverseTransaction(request, reverseTxnObserver);

        ArgumentCaptor<ReverseTransactionResponse> captor = ArgumentCaptor.forClass(ReverseTransactionResponse.class);
        verify(reverseTxnObserver).onNext(captor.capture());
        verify(reverseTxnObserver).onCompleted();

        ReverseTransactionResponse response = captor.getValue();
        assertEquals(reversalTxnId.toString(), response.getTransactionId());
        assertEquals("reverse:orig-1", response.getIdempotencyKey());
    }

    @Test
    @DisplayName("getEntries: returns repeated LedgerEntryItem entries")
    void testGetEntries_Success() {
        LedgerEntry entry = new LedgerEntry(1L, UUID.randomUUID(), sourceAccountId, -2000L, "INR", 8000L, Instant.now());
        when(ledgerService.getEntries(sourceAccountId, 10)).thenReturn(List.of(entry));

        GetEntriesRequest request = GetEntriesRequest.newBuilder()
                .setAccountId(sourceAccountId.toString())
                .setLimit(10)
                .build();

        grpcService.getEntries(request, getEntriesObserver);

        ArgumentCaptor<GetEntriesResponse> captor = ArgumentCaptor.forClass(GetEntriesResponse.class);
        verify(getEntriesObserver).onNext(captor.capture());
        verify(getEntriesObserver).onCompleted();

        GetEntriesResponse response = captor.getValue();
        assertEquals(sourceAccountId.toString(), response.getAccountId());
        assertEquals(1, response.getEntriesCount());
        assertEquals(-2000L, response.getEntries(0).getAmount());
    }

    @Test
    @DisplayName("getBalanceAtTime: returns GetBalanceAtTimeResponse")
    void testGetBalanceAtTime_Success() {
        Instant at = Instant.now();
        when(ledgerService.getBalanceAtTime(eq(sourceAccountId), any(Instant.class)))
                .thenReturn(Optional.of(12000L));

        GetBalanceAtTimeRequest request = GetBalanceAtTimeRequest.newBuilder()
                .setAccountId(sourceAccountId.toString())
                .setAt(at.toString())
                .build();

        grpcService.getBalanceAtTime(request, getBalanceObserver);

        ArgumentCaptor<GetBalanceAtTimeResponse> captor = ArgumentCaptor.forClass(GetBalanceAtTimeResponse.class);
        verify(getBalanceObserver).onNext(captor.capture());
        verify(getBalanceObserver).onCompleted();

        GetBalanceAtTimeResponse response = captor.getValue();
        assertTrue(response.getFound());
        assertEquals(12000L, response.getBalance());
    }
}
