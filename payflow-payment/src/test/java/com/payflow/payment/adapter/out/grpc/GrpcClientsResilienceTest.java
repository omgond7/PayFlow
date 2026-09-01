package com.payflow.payment.adapter.out.grpc;

import com.payflow.account.v1.AccountServiceGrpc;
import com.payflow.account.v1.DebitAccountRequest;
import com.payflow.account.v1.DebitAccountResponse;
import com.payflow.account.v1.HoldFundsRequest;
import com.payflow.account.v1.HoldFundsResponse;
import com.payflow.account.v1.ReleaseFundsRequest;
import com.payflow.account.v1.ReleaseFundsResponse;
import com.payflow.account.v1.ReverseDebitRequest;
import com.payflow.account.v1.ReverseDebitResponse;
import com.payflow.ledger.v1.LedgerServiceGrpc;
import com.payflow.ledger.v1.PostTransactionRequest;
import com.payflow.ledger.v1.PostTransactionResponse;
import com.payflow.ledger.v1.ReverseTransactionRequest;
import com.payflow.ledger.v1.ReverseTransactionResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class GrpcClientsResilienceTest {

    @Mock
    private AccountServiceGrpc.AccountServiceBlockingStub accountStub;

    @Mock
    private LedgerServiceGrpc.LedgerServiceBlockingStub ledgerStub;

    private AccountServiceGrpcClient accountClient;
    private LedgerServiceGrpcClient ledgerClient;

    private UUID accountId;
    private UUID paymentId;
    private UUID destAccountId;

    @BeforeEach
    void setUp() {
        lenient().when(accountStub.withDeadlineAfter(any(Long.class), any())).thenReturn(accountStub);
        lenient().when(ledgerStub.withDeadlineAfter(any(Long.class), any())).thenReturn(ledgerStub);

        accountClient = new AccountServiceGrpcClient(accountStub);
        ledgerClient = new LedgerServiceGrpcClient(ledgerStub);

        accountId = UUID.randomUUID();
        paymentId = UUID.randomUUID();
        destAccountId = UUID.randomUUID();
    }

    @Test
    @DisplayName("AccountServiceGrpcClient: holdFunds delegates to blocking stub")
    void testAccountClient_HoldFunds() {
        when(accountStub.holdFunds(any(HoldFundsRequest.class))).thenReturn(HoldFundsResponse.getDefaultInstance());

        accountClient.holdFunds(accountId, paymentId, 3000L, "INR");

        verify(accountStub).holdFunds(any(HoldFundsRequest.class));
    }

    @Test
    @DisplayName("AccountServiceGrpcClient: releaseFunds delegates to blocking stub")
    void testAccountClient_ReleaseFunds() {
        when(accountStub.releaseFunds(any(ReleaseFundsRequest.class))).thenReturn(ReleaseFundsResponse.getDefaultInstance());

        accountClient.releaseFunds(accountId, paymentId);

        verify(accountStub).releaseFunds(any(ReleaseFundsRequest.class));
    }

    @Test
    @DisplayName("AccountServiceGrpcClient: debitAccount delegates to blocking stub")
    void testAccountClient_DebitAccount() {
        when(accountStub.debitAccount(any(DebitAccountRequest.class))).thenReturn(DebitAccountResponse.getDefaultInstance());

        accountClient.debitAccount(accountId, paymentId, 3000L, "INR");

        verify(accountStub).debitAccount(any(DebitAccountRequest.class));
    }

    @Test
    @DisplayName("AccountServiceGrpcClient: reverseDebit delegates to blocking stub")
    void testAccountClient_ReverseDebit() {
        when(accountStub.reverseDebit(any(ReverseDebitRequest.class))).thenReturn(ReverseDebitResponse.getDefaultInstance());

        accountClient.reverseDebit(accountId, paymentId);

        verify(accountStub).reverseDebit(any(ReverseDebitRequest.class));
    }

    @Test
    @DisplayName("LedgerServiceGrpcClient: postTransaction delegates to blocking stub")
    void testLedgerClient_PostTransaction() {
        when(ledgerStub.postTransaction(any(PostTransactionRequest.class))).thenReturn(PostTransactionResponse.getDefaultInstance());

        ledgerClient.postTransaction(paymentId, accountId, destAccountId, 5000L, "INR", "idem-client-1");

        verify(ledgerStub).postTransaction(any(PostTransactionRequest.class));
    }

    @Test
    @DisplayName("LedgerServiceGrpcClient: reverseTransaction delegates to blocking stub")
    void testLedgerClient_ReverseTransaction() {
        when(ledgerStub.reverseTransaction(any(ReverseTransactionRequest.class))).thenReturn(ReverseTransactionResponse.getDefaultInstance());

        ledgerClient.reverseTransaction(paymentId, "idem-client-1");

        verify(ledgerStub).reverseTransaction(any(ReverseTransactionRequest.class));
    }
}
