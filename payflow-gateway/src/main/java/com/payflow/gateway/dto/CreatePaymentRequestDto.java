package com.payflow.gateway.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Request payload for creating a new distributed payment transaction.
 */
public record CreatePaymentRequestDto(
        @NotNull(message = "sourceAccountId must not be null")
        UUID sourceAccountId,

        @NotNull(message = "destAccountId must not be null")
        UUID destAccountId,

        @NotNull(message = "amount must not be null")
        @Positive(message = "amount must be strictly positive")
        Long amount,

        @NotBlank(message = "currency must not be blank")
        @Size(min = 3, max = 3, message = "currency must be a 3-letter ISO code (e.g. INR)")
        String currency,

        String description,

        String metadata
) {}
