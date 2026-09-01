package com.payflow.gateway.controller;

import com.payflow.account.v1.AccountResponse;
import com.payflow.gateway.client.AccountGrpcClient;
import com.payflow.gateway.dto.AccountResponseDto;
import com.payflow.gateway.dto.CreateAccountRequestDto;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

/**
 * REST Controller exposing account management endpoints to client applications.
 */
@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private static final Logger log = LoggerFactory.getLogger(AccountController.class);

    private final AccountGrpcClient accountGrpcClient;

    public AccountController(AccountGrpcClient accountGrpcClient) {
        this.accountGrpcClient = Objects.requireNonNull(accountGrpcClient, "accountGrpcClient must not be null");
    }

    /**
     * Creates a new financial account.
     *
     * @param requestDto Account creation payload
     * @return 201 Created with initial Account details
     */
    @PostMapping
    public ResponseEntity<AccountResponseDto> createAccount(@Valid @RequestBody CreateAccountRequestDto requestDto) {
        log.info("Received REST create account request for owner: {}, type: {}",
                requestDto.ownerId(), requestDto.accountType());

        AccountResponse response = accountGrpcClient.createAccount(
                requestDto.ownerId(),
                requestDto.accountType(),
                requestDto.currency(),
                requestDto.initialBalance()
        );

        AccountResponseDto responseDto = mapToAccountDto(response);
        return ResponseEntity.status(HttpStatus.CREATED).body(responseDto);
    }

    /**
     * Retrieves account balance, hold reservations, and lifecycle status.
     *
     * @param id Account UUID
     * @return 200 OK with Account details
     */
    @GetMapping("/{id}")
    public ResponseEntity<AccountResponseDto> getAccount(@PathVariable("id") UUID id) {
        log.info("Received REST get account request for id: {}", id);

        AccountResponse response = accountGrpcClient.getAccount(id);
        AccountResponseDto responseDto = mapToAccountDto(response);
        return ResponseEntity.ok(responseDto);
    }

    private AccountResponseDto mapToAccountDto(AccountResponse proto) {
        UUID accountUuid = proto.getAccountId().isEmpty() ? null : UUID.fromString(proto.getAccountId());
        UUID ownerUuid = proto.getOwnerId().isEmpty() ? null : UUID.fromString(proto.getOwnerId());

        String accountTypeStr = proto.getAccountType().name();
        if (accountTypeStr.startsWith("ACCOUNT_TYPE_")) {
            accountTypeStr = accountTypeStr.substring("ACCOUNT_TYPE_".length());
        }

        String statusStr = proto.getStatus().name();
        if (statusStr.startsWith("ACCOUNT_STATUS_")) {
            statusStr = statusStr.substring("ACCOUNT_STATUS_".length());
        }

        return new AccountResponseDto(
                accountUuid,
                ownerUuid,
                accountTypeStr,
                proto.getCurrency(),
                proto.getBalance(),
                proto.getAvailableBalance(),
                statusStr,
                proto.getCreatedAt(),
                proto.getUpdatedAt(),
                proto.getVersion()
        );
    }
}
