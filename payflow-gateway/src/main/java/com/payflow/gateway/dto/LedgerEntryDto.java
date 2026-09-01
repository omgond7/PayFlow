package com.payflow.gateway.dto;

import java.util.UUID;

/**
 * Individual double-entry ledger journal record.
 */
public record LedgerEntryDto(
        long id,
        UUID transactionId,
        UUID accountId,
        long amount,
        String currency,
        long balanceAfter,
        String createdAt
) {}
