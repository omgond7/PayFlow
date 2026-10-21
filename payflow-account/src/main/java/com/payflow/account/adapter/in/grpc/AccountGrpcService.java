package com.payflow.account.adapter.in.grpc;

import com.payflow.account.domain.Account;
import com.payflow.account.domain.Hold;
import com.payflow.account.usecase.AccountService;
import com.payflow.account.usecase.AccountWithBalance;
import com.payflow.account.v1.AccountResponse;
import com.payflow.account.v1.AccountServiceGrpc;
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
import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Objects;
import java.util.UUID;

/**
 * Inbound gRPC adapter providing the implementation of AccountService service definition.
 * Translates protobuf requests to domain use case calls and maps domain models/exceptions to gRPC messages and Status codes.
 */
@GrpcService
public class AccountGrpcService extends AccountServiceGrpc.AccountServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(AccountGrpcService.class);

    private final AccountService accountService;

    @Autowired
    public AccountGrpcService(AccountService accountService) {
        this.accountService = Objects.requireNonNull(accountService, "accountService must not be null");
    }

    @Override
    public void createAccount(CreateAccountRequest request, StreamObserver<AccountResponse> responseObserver) {
        try {
            UUID ownerId = parseUuid(request.getOwnerId(), "owner_id");
            com.payflow.account.domain.AccountType accountType = mapProtoAccountType(request.getAccountType());

            Account account = accountService.createAccount(
                    ownerId,
                    accountType,
                    request.getCurrency(),
                    request.getInitialBalance()
            );

            AccountResponse response = mapToAccountResponse(account, account.getBalance(), 0L);
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void getAccount(GetAccountRequest request, StreamObserver<AccountResponse> responseObserver) {
        try {
            UUID accountId = parseUuid(request.getAccountId(), "account_id");

            AccountWithBalance accountWithBalance = accountService.getAccount(accountId);
            Account account = accountWithBalance.account();

            AccountResponse response = mapToAccountResponse(
                    account,
                    accountWithBalance.availableBalance(),
                    accountWithBalance.activeHolds()
            );
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void holdFunds(HoldFundsRequest request, StreamObserver<HoldFundsResponse> responseObserver) {
        try {
            UUID accountId = parseUuid(request.getAccountId(), "account_id");
            UUID paymentId = parseUuid(request.getPaymentId(), "payment_id");

            Hold hold = accountService.holdFunds(
                    accountId,
                    paymentId,
                    request.getAmount(),
                    request.getCurrency()
            );

            HoldFundsResponse response = HoldFundsResponse.newBuilder()
                    .setHoldId(hold.getId() != null ? hold.getId().toString() : "")
                    .setAccountId(hold.getAccountId() != null ? hold.getAccountId().toString() : "")
                    .setPaymentId(hold.getPaymentId() != null ? hold.getPaymentId().toString() : "")
                    .setAmount(hold.getAmount())
                    .setStatus(mapDomainHoldStatus(hold.getStatus()))
                    .setExpiresAt(hold.getExpiresAt() != null ? hold.getExpiresAt().toString() : "")
                    .setCreatedAt(hold.getCreatedAt() != null ? hold.getCreatedAt().toString() : "")
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void releaseFunds(ReleaseFundsRequest request, StreamObserver<ReleaseFundsResponse> responseObserver) {
        try {
            UUID accountId = parseUuid(request.getAccountId(), "account_id");
            UUID paymentId = parseUuid(request.getPaymentId(), "payment_id");

            boolean released = accountService.releaseFunds(accountId, paymentId);

            ReleaseFundsResponse response = ReleaseFundsResponse.newBuilder()
                    .setSuccess(released)
                    .setMessage(released ? "Hold released successfully" : "No active hold found to release")
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void debitAccount(DebitAccountRequest request, StreamObserver<DebitAccountResponse> responseObserver) {
        try {
            UUID accountId = parseUuid(request.getAccountId(), "account_id");
            UUID paymentId = parseUuid(request.getPaymentId(), "payment_id");

            Account account = accountService.debitAccount(
                    accountId,
                    paymentId,
                    request.getAmount(),
                    request.getCurrency()
            );

            DebitAccountResponse response = DebitAccountResponse.newBuilder()
                    .setSuccess(true)
                    .setNewBalance(account.getBalance())
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void reverseDebit(ReverseDebitRequest request, StreamObserver<ReverseDebitResponse> responseObserver) {
        try {
            UUID accountId = parseUuid(request.getAccountId(), "account_id");
            UUID paymentId = parseUuid(request.getPaymentId(), "payment_id");

            Account account = accountService.reverseDebit(accountId, paymentId);

            ReverseDebitResponse response = ReverseDebitResponse.newBuilder()
                    .setSuccess(true)
                    .setNewBalance(account.getBalance())
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void creditAccount(CreditAccountRequest request, StreamObserver<CreditAccountResponse> responseObserver) {
        try {
            UUID accountId = parseUuid(request.getAccountId(), "account_id");
            UUID paymentId = parseUuid(request.getPaymentId(), "payment_id");

            Account account = accountService.creditAccount(
                    accountId,
                    paymentId,
                    request.getAmount(),
                    request.getCurrency()
            );

            responseObserver.onNext(CreditAccountResponse.newBuilder()
                    .setSuccess(true)
                    .setNewBalance(account.getBalance())
                    .build());
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    @Override
    public void reverseCredit(ReverseCreditRequest request, StreamObserver<ReverseCreditResponse> responseObserver) {
        try {
            UUID accountId = parseUuid(request.getAccountId(), "account_id");
            UUID paymentId = parseUuid(request.getPaymentId(), "payment_id");

            Account account = accountService.reverseCredit(accountId, paymentId);

            responseObserver.onNext(ReverseCreditResponse.newBuilder()
                    .setSuccess(true)
                    .setNewBalance(account.getBalance())
                    .build());
            responseObserver.onCompleted();
        } catch (Exception ex) {
            handleError(ex, responseObserver);
        }
    }

    // --- Helper Mappings ---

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

    private AccountResponse mapToAccountResponse(Account account, long availableBalance, long activeHolds) {
        return AccountResponse.newBuilder()
                .setAccountId(account.getId() != null ? account.getId().toString() : "")
                .setOwnerId(account.getOwnerId() != null ? account.getOwnerId().toString() : "")
                .setAccountType(mapDomainAccountType(account.getAccountType()))
                .setCurrency(account.getCurrency() != null ? account.getCurrency() : "INR")
                .setBalance(account.getBalance())
                .setAvailableBalance(availableBalance)
                .setStatus(mapDomainAccountStatus(account.getStatus()))
                .setCreatedAt(account.getCreatedAt() != null ? account.getCreatedAt().toString() : "")
                .setUpdatedAt(account.getUpdatedAt() != null ? account.getUpdatedAt().toString() : "")
                .setVersion(account.getVersion())
                .build();
    }

    private com.payflow.account.domain.AccountType mapProtoAccountType(com.payflow.account.v1.AccountType protoType) {
        if (protoType == null) {
            return com.payflow.account.domain.AccountType.USER;
        }
        return switch (protoType) {
            case ACCOUNT_TYPE_MERCHANT -> com.payflow.account.domain.AccountType.MERCHANT;
            case ACCOUNT_TYPE_SYSTEM -> com.payflow.account.domain.AccountType.SYSTEM;
            case ACCOUNT_TYPE_ESCROW -> com.payflow.account.domain.AccountType.ESCROW;
            case ACCOUNT_TYPE_USER, ACCOUNT_TYPE_UNSPECIFIED, UNRECOGNIZED -> com.payflow.account.domain.AccountType.USER;
        };
    }

    private com.payflow.account.v1.AccountType mapDomainAccountType(com.payflow.account.domain.AccountType domainType) {
        if (domainType == null) {
            return com.payflow.account.v1.AccountType.ACCOUNT_TYPE_USER;
        }
        return switch (domainType) {
            case USER -> com.payflow.account.v1.AccountType.ACCOUNT_TYPE_USER;
            case MERCHANT -> com.payflow.account.v1.AccountType.ACCOUNT_TYPE_MERCHANT;
            case SYSTEM -> com.payflow.account.v1.AccountType.ACCOUNT_TYPE_SYSTEM;
            case ESCROW -> com.payflow.account.v1.AccountType.ACCOUNT_TYPE_ESCROW;
        };
    }

    private com.payflow.account.v1.AccountStatus mapDomainAccountStatus(com.payflow.account.domain.AccountStatus domainStatus) {
        if (domainStatus == null) {
            return com.payflow.account.v1.AccountStatus.ACCOUNT_STATUS_ACTIVE;
        }
        return switch (domainStatus) {
            case ACTIVE -> com.payflow.account.v1.AccountStatus.ACCOUNT_STATUS_ACTIVE;
            case SUSPENDED -> com.payflow.account.v1.AccountStatus.ACCOUNT_STATUS_SUSPENDED;
            case CLOSED -> com.payflow.account.v1.AccountStatus.ACCOUNT_STATUS_CLOSED;
        };
    }

    private com.payflow.account.v1.HoldStatus mapDomainHoldStatus(com.payflow.account.domain.HoldStatus domainStatus) {
        if (domainStatus == null) {
            return com.payflow.account.v1.HoldStatus.HOLD_STATUS_UNSPECIFIED;
        }
        return switch (domainStatus) {
            case ACTIVE -> com.payflow.account.v1.HoldStatus.HOLD_STATUS_ACTIVE;
            case CAPTURED -> com.payflow.account.v1.HoldStatus.HOLD_STATUS_CAPTURED;
            case RELEASED -> com.payflow.account.v1.HoldStatus.HOLD_STATUS_RELEASED;
            case EXPIRED -> com.payflow.account.v1.HoldStatus.HOLD_STATUS_EXPIRED;
        };
    }

    private void handleError(Throwable ex, StreamObserver<?> responseObserver) {
        if (ex instanceof PayFlowException pex) {
            Status status = mapErrorCodeToGrpcStatus(pex.getCode());
            log.warn("Domain exception in gRPC handling [code={}]: {}", pex.getCode(), pex.getMessage());
            responseObserver.onError(status.withDescription(pex.getMessage()).withCause(pex).asRuntimeException());
        } else if (ex instanceof IllegalArgumentException iae) {
            log.warn("Illegal argument in gRPC handling: {}", iae.getMessage());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(iae.getMessage()).withCause(iae).asRuntimeException());
        } else {
            log.error("Internal error in gRPC handler", ex);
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
