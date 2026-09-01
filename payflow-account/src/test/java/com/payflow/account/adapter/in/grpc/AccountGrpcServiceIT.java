package com.payflow.account.adapter.in.grpc;

import com.payflow.account.domain.Account;
import com.payflow.account.domain.Hold;
import com.payflow.account.usecase.AccountService;
import com.payflow.account.usecase.AccountWithBalance;
import com.payflow.account.v1.AccountResponse;
import com.payflow.account.v1.AccountServiceGrpc;
import com.payflow.account.v1.AccountType;
import com.payflow.account.v1.CreateAccountRequest;
import com.payflow.account.v1.DebitAccountRequest;
import com.payflow.account.v1.DebitAccountResponse;
import com.payflow.account.v1.GetAccountRequest;
import com.payflow.account.v1.HoldFundsRequest;
import com.payflow.account.v1.HoldFundsResponse;
import com.payflow.account.v1.HoldStatus;
import com.payflow.account.v1.ReleaseFundsRequest;
import com.payflow.account.v1.ReleaseFundsResponse;
import com.payflow.account.v1.ReverseDebitRequest;
import com.payflow.account.v1.ReverseDebitResponse;
import com.payflow.common.error.PayFlowException;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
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
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AccountGrpcServiceIT {

    @Mock
    private AccountService accountService;

    private Server inProcessServer;
    private ManagedChannel inProcessChannel;
    private AccountServiceGrpc.AccountServiceBlockingStub blockingStub;

    private UUID accountId;
    private UUID ownerId;
    private UUID paymentId;

    @BeforeEach
    void setUp() throws IOException {
        String serverName = InProcessServerBuilder.generateName();
        AccountGrpcService grpcService = new AccountGrpcService(accountService);

        inProcessServer = InProcessServerBuilder.forName(serverName)
                .directExecutor()
                .addService(grpcService)
                .build()
                .start();

        inProcessChannel = InProcessChannelBuilder.forName(serverName)
                .directExecutor()
                .build();

        blockingStub = AccountServiceGrpc.newBlockingStub(inProcessChannel);

        accountId = UUID.randomUUID();
        ownerId = UUID.randomUUID();
        paymentId = UUID.randomUUID();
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
    @DisplayName("gRPC RPC CreateAccount: verifies serialization and stub response")
    void testGrpcCreateAccount() {
        Account domainAccount = new Account(accountId, ownerId, com.payflow.account.domain.AccountType.USER, "INR", 10000L);
        when(accountService.createAccount(eq(ownerId), eq(com.payflow.account.domain.AccountType.USER), eq("INR"), eq(10000L)))
                .thenReturn(domainAccount);

        CreateAccountRequest request = CreateAccountRequest.newBuilder()
                .setOwnerId(ownerId.toString())
                .setAccountType(AccountType.ACCOUNT_TYPE_USER)
                .setCurrency("INR")
                .setInitialBalance(10000L)
                .build();

        AccountResponse response = blockingStub.createAccount(request);

        assertNotNull(response);
        assertEquals(accountId.toString(), response.getAccountId());
        assertEquals(ownerId.toString(), response.getOwnerId());
        assertEquals(10000L, response.getBalance());
        assertEquals("INR", response.getCurrency());
    }

    @Test
    @DisplayName("gRPC RPC GetAccount: verifies retrieval and status code")
    void testGrpcGetAccount() {
        Account domainAccount = new Account(accountId, ownerId, com.payflow.account.domain.AccountType.USER, "INR", 20000L);
        AccountWithBalance accountWithBalance = new AccountWithBalance(domainAccount, 17000L, 3000L);
        when(accountService.getAccount(accountId)).thenReturn(accountWithBalance);

        GetAccountRequest request = GetAccountRequest.newBuilder()
                .setAccountId(accountId.toString())
                .build();

        AccountResponse response = blockingStub.getAccount(request);

        assertNotNull(response);
        assertEquals(accountId.toString(), response.getAccountId());
        assertEquals(20000L, response.getBalance());
        assertEquals(17000L, response.getAvailableBalance());
    }

    @Test
    @DisplayName("gRPC RPC HoldFunds: insufficient funds translates to FAILED_PRECONDITION")
    void testGrpcHoldFunds_InsufficientFunds_FailedPrecondition() {
        when(accountService.holdFunds(eq(accountId), eq(paymentId), eq(50000L), eq("INR")))
                .thenThrow(PayFlowException.insufficientFunds("Insufficient spendable funds"));

        HoldFundsRequest request = HoldFundsRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .setAmount(50000L)
                .setCurrency("INR")
                .build();

        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class, () ->
                blockingStub.holdFunds(request));

        assertEquals(Status.Code.FAILED_PRECONDITION, ex.getStatus().getCode());
        assertTrue(ex.getMessage().contains("Insufficient spendable funds"));
    }

    @Test
    @DisplayName("gRPC RPC HoldFunds: success case")
    void testGrpcHoldFunds_Success() {
        UUID holdId = UUID.randomUUID();
        Hold hold = new Hold(holdId, accountId, paymentId, 4000L, Instant.now().plusSeconds(900));
        when(accountService.holdFunds(eq(accountId), eq(paymentId), eq(4000L), eq("INR")))
                .thenReturn(hold);

        HoldFundsRequest request = HoldFundsRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .setAmount(4000L)
                .setCurrency("INR")
                .build();

        HoldFundsResponse response = blockingStub.holdFunds(request);

        assertNotNull(response);
        assertEquals(holdId.toString(), response.getHoldId());
        assertEquals(HoldStatus.HOLD_STATUS_ACTIVE, response.getStatus());
        assertEquals(4000L, response.getAmount());
    }

    @Test
    @DisplayName("gRPC RPC ReleaseFunds: success case")
    void testGrpcReleaseFunds_Success() {
        when(accountService.releaseFunds(eq(accountId), eq(paymentId))).thenReturn(true);

        ReleaseFundsRequest request = ReleaseFundsRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .build();

        ReleaseFundsResponse response = blockingStub.releaseFunds(request);

        assertNotNull(response);
        assertTrue(response.getSuccess());
    }

    @Test
    @DisplayName("gRPC RPC DebitAccount: success case")
    void testGrpcDebitAccount_Success() {
        Account domainAccount = new Account(accountId, ownerId, com.payflow.account.domain.AccountType.USER, "INR", 6000L);
        when(accountService.debitAccount(eq(accountId), eq(paymentId), eq(4000L), eq("INR")))
                .thenReturn(domainAccount);

        DebitAccountRequest request = DebitAccountRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .setAmount(4000L)
                .setCurrency("INR")
                .build();

        DebitAccountResponse response = blockingStub.debitAccount(request);

        assertNotNull(response);
        assertTrue(response.getSuccess());
        assertEquals(6000L, response.getNewBalance());
    }

    @Test
    @DisplayName("gRPC RPC ReverseDebit: success case")
    void testGrpcReverseDebit_Success() {
        Account domainAccount = new Account(accountId, ownerId, com.payflow.account.domain.AccountType.USER, "INR", 10000L);
        when(accountService.reverseDebit(eq(accountId), eq(paymentId)))
                .thenReturn(domainAccount);

        ReverseDebitRequest request = ReverseDebitRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .build();

        ReverseDebitResponse response = blockingStub.reverseDebit(request);

        assertNotNull(response);
        assertTrue(response.getSuccess());
        assertEquals(10000L, response.getNewBalance());
    }
}
