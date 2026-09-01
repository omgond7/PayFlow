package com.payflow.gateway.dto;

import java.util.List;
import java.util.UUID;

/**
 * Collection response containing chronological entries for an account.
 */
public record LedgerEntriesResponseDto(
        UUID accountId,
        int count,
        List<LedgerEntryDto> entries
) {}
