package com.payflow.gateway.dto;

import java.util.UUID;

/**
 * Standard payment resource response representation.
 */
public record PaymentResponseDto(
        UUID paymentId,
        String idempotencyKey,
        UUID sourceAccountId,
        UUID destAccountId,
        long amount,
        String currency,
        String status,
        String description,
        String errorMessage,
        String createdAt,
        String updatedAt,
        String completedAt,
        int version
) {}
