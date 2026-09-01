package com.payflow.ledger.usecase;

import com.payflow.ledger.domain.LedgerTransaction;

import java.util.Objects;

/**
 * Result of a post or reverse transaction use case call.
 *
 * @param transaction the posted or reversed LedgerTransaction
 * @param isIdempotentReplay true if transaction already existed under this idempotency key
 */
public record PostTransactionResult(
        LedgerTransaction transaction,
        boolean isIdempotentReplay
) {
    public PostTransactionResult {
        Objects.requireNonNull(transaction, "transaction must not be null");
    }
}
