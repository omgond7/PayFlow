package com.payflow.payment.port;

import java.util.UUID;

/**
 * Port interface defining outbound communication from Payment Service to Account Service.
 */
public interface AccountServicePort {

    /**
     * Places a temporary hold / reservation on the source account's funds.
     *
     * @param accountId Source Account UUID
     * @param paymentId Payment UUID
     * @param amount    Amount in smallest currency units
     * @param currency  Currency code (e.g. INR, USD)
     */
    void holdFunds(UUID accountId, UUID paymentId, long amount, String currency);

    /**
     * Releases an active fund hold (compensation action for hold).
     *
     * @param accountId Source Account UUID
     * @param paymentId Payment UUID
     */
    void releaseFunds(UUID accountId, UUID paymentId);

    /**
     * Debits the held amount from the source account.
     *
     * @param accountId Source Account UUID
     * @param paymentId Payment UUID
     * @param amount    Amount in smallest currency units
     * @param currency  Currency code
     */
    void debitAccount(UUID accountId, UUID paymentId, long amount, String currency);

    /**
     * Reverses a previous debit from the source account (compensation action for debit).
     *
     * @param accountId Source Account UUID
     * @param paymentId Payment UUID
     */
    void reverseDebit(UUID accountId, UUID paymentId);
}
