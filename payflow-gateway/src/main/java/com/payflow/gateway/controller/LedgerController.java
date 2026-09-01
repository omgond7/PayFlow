package com.payflow.gateway.controller;

import com.payflow.gateway.client.LedgerGrpcClient;
import com.payflow.gateway.dto.BalanceResponseDto;
import com.payflow.gateway.dto.LedgerEntriesResponseDto;
import com.payflow.gateway.dto.LedgerEntryDto;
import com.payflow.ledger.v1.GetBalanceAtTimeResponse;
import com.payflow.ledger.v1.GetEntriesResponse;
import com.payflow.ledger.v1.LedgerEntryItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * REST Controller exposing double-entry ledger queries and historical audit logs.
 */
@RestController
@RequestMapping("/api/v1/ledger")
public class LedgerController {

    private static final Logger log = LoggerFactory.getLogger(LedgerController.class);

    private final LedgerGrpcClient ledgerGrpcClient;

    public LedgerController(LedgerGrpcClient ledgerGrpcClient) {
        this.ledgerGrpcClient = Objects.requireNonNull(ledgerGrpcClient, "ledgerGrpcClient must not be null");
    }

    /**
     * Lists chronological double-entry journal entries for a given account.
     *
     * @param accountId Account UUID
     * @param limit     Max number of entries to return (default 50)
     * @return 200 OK with list of LedgerEntryDto
     */
    @GetMapping("/{accountId}/entries")
    public ResponseEntity<LedgerEntriesResponseDto> getEntries(
            @PathVariable("accountId") UUID accountId,
            @RequestParam(value = "limit", defaultValue = "50") int limit) {

        log.info("Received REST get ledger entries for accountId: {}, limit: {}", accountId, limit);

        GetEntriesResponse response = ledgerGrpcClient.getEntries(accountId, limit);

        List<LedgerEntryDto> entryDtos = response.getEntriesList().stream()
                .map(this::mapToLedgerEntryDto)
                .toList();

        UUID acctUuid = response.getAccountId().isEmpty() ? accountId : UUID.fromString(response.getAccountId());
        LedgerEntriesResponseDto responseDto = new LedgerEntriesResponseDto(
                acctUuid,
                entryDtos.size(),
                entryDtos
        );

        return ResponseEntity.ok(responseDto);
    }

    /**
     * Queries the point-in-time balance for an account at a specific historical timestamp.
     *
     * @param accountId   Account UUID
     * @param atTimestamp ISO-8601 UTC timestamp string (optional, defaults to now)
     * @return 200 OK with BalanceResponseDto
     */
    @GetMapping("/{accountId}/balance-at")
    public ResponseEntity<BalanceResponseDto> getBalanceAtTime(
            @PathVariable("accountId") UUID accountId,
            @RequestParam(value = "at", required = false) String atTimestamp) {

        log.info("Received REST get balance at time for accountId: {}, at: {}", accountId, atTimestamp);

        GetBalanceAtTimeResponse response = ledgerGrpcClient.getBalanceAtTime(accountId, atTimestamp);

        UUID acctUuid = response.getAccountId().isEmpty() ? accountId : UUID.fromString(response.getAccountId());
        BalanceResponseDto responseDto = new BalanceResponseDto(
                acctUuid,
                response.getBalance(),
                response.getFound(),
                response.getAt()
        );

        return ResponseEntity.ok(responseDto);
    }

    private LedgerEntryDto mapToLedgerEntryDto(LedgerEntryItem proto) {
        UUID txnUuid = proto.getTransactionId().isEmpty() ? null : UUID.fromString(proto.getTransactionId());
        UUID acctUuid = proto.getAccountId().isEmpty() ? null : UUID.fromString(proto.getAccountId());

        return new LedgerEntryDto(
                proto.getId(),
                txnUuid,
                acctUuid,
                proto.getAmount(),
                proto.getCurrency(),
                proto.getBalanceAfter(),
                proto.getCreatedAt()
        );
    }
}
