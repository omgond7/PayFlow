package com.payflow.gateway.dto;

import java.util.UUID;

/**
 * Historical point-in-time balance query response.
 */
public record BalanceResponseDto(
        UUID accountId,
        long balance,
        boolean found,
        String at
) {}
