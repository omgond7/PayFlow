package com.payflow.gateway.client;

import com.payflow.account.v1.AccountResponse;
import com.payflow.account.v1.AccountServiceGrpc;
import com.payflow.account.v1.AccountType;
import com.payflow.account.v1.CreateAccountRequest;
import com.payflow.account.v1.GetAccountRequest;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Outbound gRPC client connecting API Gateway to Account Service.
 */
@Service
public class AccountGrpcClient {

    private static final Logger log = LoggerFactory.getLogger(AccountGrpcClient.class);
    private static final long GRPC_DEADLINE_SECONDS = 10L;

    @GrpcClient("account-service")
    private AccountServiceGrpc.AccountServiceBlockingStub accountStub;

    public AccountGrpcClient() {
    }

    public AccountGrpcClient(AccountServiceGrpc.AccountServiceBlockingStub accountStub) {
        this.accountStub = accountStub;
    }

    /**
     * Proxies account creation request to Account gRPC Service.
     */
    public AccountResponse createAccount(
            UUID ownerId,
            String accountTypeStr,
            String currency,
            long initialBalance) {

        log.info("Gateway proxying CreateAccount for ownerId: {}", ownerId);

        AccountType protoType = AccountType.ACCOUNT_TYPE_USER;
        if (accountTypeStr != null) {
            try {
                protoType = AccountType.valueOf("ACCOUNT_TYPE_" + accountTypeStr.trim().toUpperCase());
            } catch (IllegalArgumentException ignored) {
                // Default to USER if unrecognized
            }
        }

        CreateAccountRequest request = CreateAccountRequest.newBuilder()
                .setOwnerId(ownerId != null ? ownerId.toString() : "")
                .setAccountType(protoType)
                .setCurrency(currency != null ? currency : "INR")
                .setInitialBalance(initialBalance)
                .build();

        return accountStub.withDeadlineAfter(GRPC_DEADLINE_SECONDS, TimeUnit.SECONDS)
                .createAccount(request);
    }

    /**
     * Proxies account retrieval request to Account gRPC Service.
     */
    public AccountResponse getAccount(UUID accountId) {
        log.info("Gateway proxying GetAccount for accountId: {}", accountId);

        GetAccountRequest request = GetAccountRequest.newBuilder()
                .setAccountId(accountId != null ? accountId.toString() : "")
                .build();

        return accountStub.withDeadlineAfter(GRPC_DEADLINE_SECONDS, TimeUnit.SECONDS)
                .getAccount(request);
    }
}
