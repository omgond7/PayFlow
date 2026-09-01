package com.payflow.gateway.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Request payload for creating a new bank / wallet account.
 */
public record CreateAccountRequestDto(
        @NotNull(message = "ownerId must not be null")
        UUID ownerId,

        String accountType,

        @NotBlank(message = "currency must not be blank")
        @Size(min = 3, max = 3, message = "currency must be a 3-letter ISO code (e.g. INR)")
        String currency,

        @NotNull(message = "initialBalance must not be null")
        @Min(value = 0, message = "initialBalance must be non-negative")
        Long initialBalance
) {}
