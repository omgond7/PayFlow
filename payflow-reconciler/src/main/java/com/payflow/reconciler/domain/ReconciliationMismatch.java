package com.payflow.reconciler.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Encapsulates an individual financial data discrepancy detected between payments and the ledger.
 */
public record ReconciliationMismatch(
        UUID paymentId,
        MismatchType mismatchType,
        String expectedValue,
        String actualValue,
        String message,
        Instant detectedAt
) {
    public ReconciliationMismatch(UUID paymentId, MismatchType mismatchType, String expectedValue, String actualValue, String message) {
        this(paymentId, mismatchType, expectedValue, actualValue, message, Instant.now());
    }
}
