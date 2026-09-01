package com.payflow.payment.adapter.out.grpc;

import com.payflow.account.v1.AccountServiceGrpc;
import com.payflow.account.v1.DebitAccountRequest;
import com.payflow.account.v1.HoldFundsRequest;
import com.payflow.account.v1.ReleaseFundsRequest;
import com.payflow.account.v1.ReverseDebitRequest;
import com.payflow.payment.port.AccountServicePort;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Outbound gRPC client connecting Payment Service to Account Service.
 * Wrapped with Resilience4j @CircuitBreaker and @Retry for enterprise-grade fault tolerance.
 */
@Service
public class AccountServiceGrpcClient implements AccountServicePort {

    private static final Logger log = LoggerFactory.getLogger(AccountServiceGrpcClient.class);

    @GrpcClient("account-service")
    private AccountServiceGrpc.AccountServiceBlockingStub accountStub;

    public AccountServiceGrpcClient() {
    }

    public AccountServiceGrpcClient(AccountServiceGrpc.AccountServiceBlockingStub accountStub) {
        this.accountStub = accountStub;
    }

    @Override
    @CircuitBreaker(name = "accountService")
    @Retry(name = "accountService")
    public void holdFunds(UUID accountId, UUID paymentId, long amount, String currency) {
        log.info("Calling AccountService.HoldFunds for payment {} on account {}", paymentId, accountId);
        HoldFundsRequest request = HoldFundsRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .setAmount(amount)
                .setCurrency(currency)
                .build();
        accountStub.holdFunds(request);
    }

    @Override
    @CircuitBreaker(name = "accountService")
    @Retry(name = "accountService")
    public void releaseFunds(UUID accountId, UUID paymentId) {
        log.info("Calling AccountService.ReleaseFunds for payment {} on account {}", paymentId, accountId);
        ReleaseFundsRequest request = ReleaseFundsRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .build();
        accountStub.releaseFunds(request);
    }

    @Override
    @CircuitBreaker(name = "accountService")
    @Retry(name = "accountService")
    public void debitAccount(UUID accountId, UUID paymentId, long amount, String currency) {
        log.info("Calling AccountService.DebitAccount for payment {} on account {}", paymentId, accountId);
        DebitAccountRequest request = DebitAccountRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .setAmount(amount)
                .setCurrency(currency)
                .build();
        accountStub.debitAccount(request);
    }

    @Override
    @CircuitBreaker(name = "accountService")
    @Retry(name = "accountService")
    public void reverseDebit(UUID accountId, UUID paymentId) {
        log.info("Calling AccountService.ReverseDebit for payment {} on account {}", paymentId, accountId);
        ReverseDebitRequest request = ReverseDebitRequest.newBuilder()
                .setAccountId(accountId.toString())
                .setPaymentId(paymentId.toString())
                .build();
        accountStub.reverseDebit(request);
    }
}
