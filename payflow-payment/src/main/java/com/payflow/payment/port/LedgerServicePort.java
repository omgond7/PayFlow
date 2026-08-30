package com.payflow.payment.port;

import java.util.UUID;

/**
 * Port interface defining outbound communication from Payment Service to Ledger Service.
 */
public interface LedgerServicePort {

    /**
     * Posts a double-entry transaction to the immutable ledger.
     *
     * @param paymentId       Payment UUID
     * @param sourceAccountId Source Account UUID
     * @param destAccountId   Destination Account UUID
     * @param amount          Transfer amount in smallest currency units
     * @param currency        Currency code (e.g. INR, USD)
     * @param idempotencyKey  Unique idempotency key for exactly-once ledger recording
     */
    void postTransaction(UUID paymentId, UUID sourceAccountId, UUID destAccountId,
                         long amount, String currency, String idempotencyKey);

    /**
     * Posts a compensating reversal transaction to the immutable ledger.
     *
     * @param paymentId      Payment UUID
     * @param idempotencyKey Unique idempotency key for the reversal transaction
     */
    void reverseTransaction(UUID paymentId, String idempotencyKey);
}
