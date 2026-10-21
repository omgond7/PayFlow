package com.payflow.account.adapter.in.grpc;

import com.payflow.account.domain.Account;
import com.payflow.account.domain.Hold;
import com.payflow.account.usecase.AccountService;
import com.payflow.account.usecase.AccountWithBalance;
import com.payflow.account.v1.AccountResponse;
import com.payflow.account.v1.AccountType;
import com.payflow.account.v1.CreateAccountRequest;
import com.payflow.account.v1.CreditAccountRequest;
import com.payflow.account.v1.CreditAccountResponse;
import com.payflow.account.v1.DebitAccountRequest;
import com.payflow.account.v1.DebitAccountResponse;
import com.payflow.account.v1.GetAccountRequest;
import com.payflow.account.v1.HoldFundsRequest;
import com.payflow.account.v1.HoldFundsResponse;
import com.payflow.account.v1.ReleaseFundsRequest;
import com.payflow.account.v1.ReleaseFundsResponse;
import com.payflow.account.v1.ReverseCreditRequest;
import com.payflow.account.v1.ReverseCreditResponse;
import com.payflow.account.v1.ReverseDebitRequest;
import com.payflow.account.v1.ReverseDebitResponse;
import com.payflow.common.error.PayFlowException;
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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AccountGrpcServiceTest {

    @Mock
    private AccountService accountService;

    @Mock
    private StreamObserver<AccountResponse> accountResponseObserver;

    @Mock
    private StreamObserver<HoldFundsResponse> holdFundsResponseObserver;

    @Mock
    private StreamObserver<ReleaseFundsResponse> releaseFundsResponseObserver;

    @Mock
    private StreamObserver<DebitAccountResponse> debitAccountResponseObserver;

    @Mock
    private StreamObserver<ReverseDebitResponse> reverseDebitResponseObserver;

    @Mock
    private StreamObserver<CreditAccountResponse> creditAccountResponseObserver;

    @Mock
    private StreamObserver<ReverseCreditResponse> reverseCreditResponseObserver;

    private AccountGrpcService grpcService;

    private UUID accountId;
    private UUID ownerId;
    private UUID paymentId;

    @BeforeEach
    void setUp() {
        grpcService = new AccountGrpcService(accountService);
        accountId = UUID.randomUUID();
        ownerId = UUID.randomUUID();
        paymentId = UUID.randomUUID();
    }

    @Test
    @DisplayName("createAccount: successfully returns AccountResponse on valid request")
    void testCreateAccount_Success() {
        CreateAccountRequest request = CreateAccountRequest.newBuilder()
                .setOwnerId(ownerId.toString())
                .setAccountType(AccountType.ACCOUNT_TYPE_USER)
                .setCurrency("INR")
                .setInitialBalance(10000L)
                .build();

        Account domainAccount = new Account(accountId, ownerId, com.payflow.account.domain.AccountType.USER, "INR", 10000L);
        when(accountService.createAccount(eq(ownerId), eq(com.payflow.account.domain.AccountType.USER), eq("INR"), eq(10000L)))
                .thenReturn(domainAccount);

        grpcService.createAccount(request, accountResponseObserver);

        ArgumentCaptor<AccountResponse> captor = ArgumentCaptor.forClass(AccountResponse.class);
        verify(accountResponseObserver).onNext(captor.capture());
        verify(accountResponseObserver).onCompleted();

        AccountResponse response = captor.getValue();
        assertEquals(accountId.toString(), response.getAccountId());
        assertEquals(ownerId.toString(), response.getOwnerId());
        assertEquals(10000L, response.getBalance());
        assertEquals(AccountType.ACCOUNT_TYPE_USER, response.getAccountType());
        assertEquals("INR", response.getCurrency());
    }

    @Test
    @DisplayName("createAccount: invalid UUID maps to INVALID_ARGUMENT")
    void testCreateAccount_InvalidUuid() {
        CreateAccountRequest request = CreateAccountRequest.newBuilder()
                .setOwnerId("invalid-uuid-string")
                .setCurrency("INR")
                .setInitialBalance(5000L)
                .build();

        grpcService.createAccount(request, accountResponseObserver);

        ArgumentCaptor<Throwable> errorCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(accountResponseObserver).onError(errorCaptor.capture());

        assertTrue(errorCaptor.getValue() instanceof StatusRuntimeException);
        StatusRuntimeException srvEx = (StatusRuntimeException) errorCaptor.getValue();
        assertEquals(Status.Code.INVALID_ARGUMENT, srvEx.getStatus().getCode());
    }

    @Test
    @DisplayName("createAccount: duplicate account maps to ALREADY_EXISTS")
    void testCreateAccount_Conflict() {
        CreateAccountRequest request = CreateAccountRequest.newBuilder()
                .setOwnerId(ownerId.toString())
                .setCurrency("INR")
                .setInitialBalance(5000L)
                .build();

        when(accountService.createAccount(any(), any(), any(), any(Long.class)))
                .thenThrow(PayFlowException.conflict("Account already exists"));

        grpcService.createAccount(request, accountResponseObserver);

        ArgumentCaptor<Throwable> errorCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(accountResponseObserver).onError(errorCaptor.capture());

        assertTrue(errorCaptor.getValue() instanceof StatusRuntimeException);
        StatusRuntimeException srvEx = (StatusRuntimeException) errorCaptor.getValue();
        assertEquals(Status.Code.ALREADY_EXISTS, srvEx.getStatus().getCode());
    }

    @Test
    @DisplayName("getAccount: returns AccountResponse with availableBalance and activeHolds")
    void testGetAccount_Success() {
        GetAccountRequest request = GetAccountRequest.newBuilder()
                .setAccountId(accountId.toString())
                .build();

        Account domainAccount = new Account(accountId, ownerId, com.payflow.account.domain.AccountType.USER, "INR", 20000L);
        AccountWithBalance accountWithBalance = new AccountWithBalance(domainAccount, 15000L, 5000L);

        when(accountService.getAccount(accountId)).thenReturn(accountWithBalance);

        grpcService.getAccount(request, accountResponseObserver);

        ArgumentCaptor<AccountResponse> captor = ArgumentCaptor.forClass(AccountResponse.class);
        verify(accountResponseObserver).onNext(captor.capture());
        verify(accountResponseObserver).onCompleted();

        AccountResponse response = captor.getValue();
        assertEquals(accountId.toString(), response.getAccountId());
        assertEquals(20000L, response.getBalance());
        assertEquals(15000L, response.getAvailableBalance());
    }

    @Test
    @DisplayName("getAccount: non-existent account maps to NOT_FOUND")
    void testGetAccount_NotFound() {
        GetAccountRequest request = GetAccountRequest.newBuilder()
                .setAccountId(accountId.toString())
                .build();

        when(accountService.getAccount(accountId)).thenThrow(PayFlowException.notFound("Account not found"));

        grpcService.getAccount(request, accountResponseObserver);

        ArgumentCaptor<Throwable> errorCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(accountResponseObserver).onError(errorCaptor.capture());

        assertTrue(errorCaptor.getValue() instanceof StatusRuntimeException);
        StatusRuntimeException srvEx = (StatusRuntimeException) errorCaptor.getValue();
        assertEquals(Status.Code.NOT_FOUND, srvEx.getStatus().getCode());
    }

    @Test
    @DisplayName("holdFunds: successfully returns HoldFundsResponse")
    void testHoldFunds_Success() {
        HoldFundsRequest request = HoldFundsRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .setAmount(3000L)
                .setCurrency("INR")
                .build();

        UUID holdId = UUID.randomUUID();
        Hold hold = new Hold(holdId, accountId, paymentId, 3000L, Instant.now().plusSeconds(600));

        when(accountService.holdFunds(accountId, paymentId, 3000L, "INR")).thenReturn(hold);

        grpcService.holdFunds(request, holdFundsResponseObserver);

        ArgumentCaptor<HoldFundsResponse> captor = ArgumentCaptor.forClass(HoldFundsResponse.class);
        verify(holdFundsResponseObserver).onNext(captor.capture());
        verify(holdFundsResponseObserver).onCompleted();

        HoldFundsResponse response = captor.getValue();
        assertEquals(holdId.toString(), response.getHoldId());
        assertEquals(accountId.toString(), response.getAccountId());
        assertEquals(paymentId.toString(), response.getPaymentId());
        assertEquals(3000L, response.getAmount());
        assertEquals(com.payflow.account.v1.HoldStatus.HOLD_STATUS_ACTIVE, response.getStatus());
    }

    @Test
    @DisplayName("holdFunds: insufficient funds maps to FAILED_PRECONDITION")
    void testHoldFunds_InsufficientFunds() {
        HoldFundsRequest request = HoldFundsRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .setAmount(50000L)
                .setCurrency("INR")
                .build();

        when(accountService.holdFunds(accountId, paymentId, 50000L, "INR"))
                .thenThrow(PayFlowException.insufficientFunds("Insufficient available balance"));

        grpcService.holdFunds(request, holdFundsResponseObserver);

        ArgumentCaptor<Throwable> errorCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(holdFundsResponseObserver).onError(errorCaptor.capture());

        assertTrue(errorCaptor.getValue() instanceof StatusRuntimeException);
        StatusRuntimeException srvEx = (StatusRuntimeException) errorCaptor.getValue();
        assertEquals(Status.Code.FAILED_PRECONDITION, srvEx.getStatus().getCode());
    }

    @Test
    @DisplayName("releaseFunds: successfully returns ReleaseFundsResponse")
    void testReleaseFunds_Success() {
        ReleaseFundsRequest request = ReleaseFundsRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .build();

        when(accountService.releaseFunds(accountId, paymentId)).thenReturn(true);

        grpcService.releaseFunds(request, releaseFundsResponseObserver);

        ArgumentCaptor<ReleaseFundsResponse> captor = ArgumentCaptor.forClass(ReleaseFundsResponse.class);
        verify(releaseFundsResponseObserver).onNext(captor.capture());
        verify(releaseFundsResponseObserver).onCompleted();

        ReleaseFundsResponse response = captor.getValue();
        assertTrue(response.getSuccess());
    }

    @Test
    @DisplayName("debitAccount: successfully returns DebitAccountResponse with new balance")
    void testDebitAccount_Success() {
        DebitAccountRequest request = DebitAccountRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .setAmount(4000L)
                .setCurrency("INR")
                .build();

        Account account = new Account(accountId, ownerId, com.payflow.account.domain.AccountType.USER, "INR", 6000L);
        when(accountService.debitAccount(accountId, paymentId, 4000L, "INR")).thenReturn(account);

        grpcService.debitAccount(request, debitAccountResponseObserver);

        ArgumentCaptor<DebitAccountResponse> captor = ArgumentCaptor.forClass(DebitAccountResponse.class);
        verify(debitAccountResponseObserver).onNext(captor.capture());
        verify(debitAccountResponseObserver).onCompleted();

        DebitAccountResponse response = captor.getValue();
        assertTrue(response.getSuccess());
        assertEquals(6000L, response.getNewBalance());
    }

    @Test
    @DisplayName("reverseDebit: successfully returns ReverseDebitResponse with updated balance")
    void testReverseDebit_Success() {
        ReverseDebitRequest request = ReverseDebitRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .build();

        Account account = new Account(accountId, ownerId, com.payflow.account.domain.AccountType.USER, "INR", 10000L);
        when(accountService.reverseDebit(accountId, paymentId)).thenReturn(account);

        grpcService.reverseDebit(request, reverseDebitResponseObserver);

        ArgumentCaptor<ReverseDebitResponse> captor = ArgumentCaptor.forClass(ReverseDebitResponse.class);
        verify(reverseDebitResponseObserver).onNext(captor.capture());
        verify(reverseDebitResponseObserver).onCompleted();

        ReverseDebitResponse response = captor.getValue();
        assertTrue(response.getSuccess());
        assertEquals(10000L, response.getNewBalance());
    }

    @Test
    @DisplayName("creditAccount: returns CreditAccountResponse with the destination's new balance")
    void testCreditAccount_Success() {
        CreditAccountRequest request = CreditAccountRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .setAmount(4000L)
                .setCurrency("INR")
                .build();

        Account account = new Account(accountId, ownerId, com.payflow.account.domain.AccountType.MERCHANT, "INR", 4000L);
        when(accountService.creditAccount(accountId, paymentId, 4000L, "INR")).thenReturn(account);

        grpcService.creditAccount(request, creditAccountResponseObserver);

        ArgumentCaptor<CreditAccountResponse> captor = ArgumentCaptor.forClass(CreditAccountResponse.class);
        verify(creditAccountResponseObserver).onNext(captor.capture());
        verify(creditAccountResponseObserver).onCompleted();
        assertTrue(captor.getValue().getSuccess());
        assertEquals(4000L, captor.getValue().getNewBalance());
    }

    @Test
    @DisplayName("creditAccount: a missing account maps to gRPC NOT_FOUND")
    void testCreditAccount_NotFound() {
        CreditAccountRequest request = CreditAccountRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .setAmount(4000L)
                .setCurrency("INR")
                .build();
        when(accountService.creditAccount(accountId, paymentId, 4000L, "INR"))
                .thenThrow(PayFlowException.notFound("Account not found: " + accountId));

        grpcService.creditAccount(request, creditAccountResponseObserver);

        ArgumentCaptor<Throwable> captor = ArgumentCaptor.forClass(Throwable.class);
        verify(creditAccountResponseObserver).onError(captor.capture());
        assertEquals(Status.Code.NOT_FOUND, ((StatusRuntimeException) captor.getValue()).getStatus().getCode());
    }

    @Test
    @DisplayName("creditAccount: a malformed payment id is rejected as INVALID_ARGUMENT")
    void testCreditAccount_InvalidPaymentId() {
        CreditAccountRequest request = CreditAccountRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId("not-a-uuid")
                .setAmount(4000L)
                .setCurrency("INR")
                .build();

        grpcService.creditAccount(request, creditAccountResponseObserver);

        ArgumentCaptor<Throwable> captor = ArgumentCaptor.forClass(Throwable.class);
        verify(creditAccountResponseObserver).onError(captor.capture());
        assertEquals(Status.Code.INVALID_ARGUMENT, ((StatusRuntimeException) captor.getValue()).getStatus().getCode());
    }

    @Test
    @DisplayName("reverseCredit: returns ReverseCreditResponse with the balance after the reversal")
    void testReverseCredit_Success() {
        ReverseCreditRequest request = ReverseCreditRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .build();

        Account account = new Account(accountId, ownerId, com.payflow.account.domain.AccountType.MERCHANT, "INR", 0L);
        when(accountService.reverseCredit(accountId, paymentId)).thenReturn(account);

        grpcService.reverseCredit(request, reverseCreditResponseObserver);

        ArgumentCaptor<ReverseCreditResponse> captor = ArgumentCaptor.forClass(ReverseCreditResponse.class);
        verify(reverseCreditResponseObserver).onNext(captor.capture());
        verify(reverseCreditResponseObserver).onCompleted();
        assertTrue(captor.getValue().getSuccess());
        assertEquals(0L, captor.getValue().getNewBalance());
    }
}
