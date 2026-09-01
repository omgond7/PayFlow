package com.payflow.gateway.dto;

import java.util.UUID;

/**
 * Standard account resource response representation.
 */
public record AccountResponseDto(
        UUID accountId,
        UUID ownerId,
        String accountType,
        String currency,
        long balance,
        long availableBalance,
        String status,
        String createdAt,
        String updatedAt,
        int version
) {}
