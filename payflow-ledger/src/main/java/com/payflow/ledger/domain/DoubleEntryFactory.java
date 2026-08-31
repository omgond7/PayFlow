package com.payflow.ledger.domain;

import java.util.List;
import java.util.UUID;

/**
 * Factory and validator for double-entry bookkeeping transactions.
 * Enforces the core accounting invariant: sum of debits and credits must equal zero.
 */
public final class DoubleEntryFactory {

    private DoubleEntryFactory() {
        // utility class
    }

    /**
     * Creates a balanced pair of ledger entries for a fund transfer:
     * 1. Source Account: debit (negative amount)
     * 2. Destination Account: credit (positive amount)
     *
     * @param transactionId      Parent transaction UUID
     * @param sourceAccountId    Source Account UUID
     * @param destAccountId      Destination Account UUID
     * @param amount             Transfer amount (positive magnitude)
     * @param currency           Currency code (e.g. INR)
     * @param sourceBalanceAfter New balance for source account after debit
     * @param destBalanceAfter   New balance for destination account after credit
     * @return List containing both balanced entries
     */
    public static List<LedgerEntry> createDoubleEntry(UUID transactionId,
                                                      UUID sourceAccountId,
                                                      UUID destAccountId,
                                                      long amount,
                                                      String currency,
                                                      long sourceBalanceAfter,
                                                      long destBalanceAfter) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Transfer amount must be strictly positive, was: " + amount);
        }

        LedgerEntry debitEntry = new LedgerEntry(
                transactionId,
                sourceAccountId,
                -amount,
                currency,
                sourceBalanceAfter
        );

        LedgerEntry creditEntry = new LedgerEntry(
                transactionId,
                destAccountId,
                amount,
                currency,
                destBalanceAfter
        );

        List<LedgerEntry> entries = List.of(debitEntry, creditEntry);
        validate(entries);
        return entries;
    }

    /**
     * Validates that the sum of amounts across all entries in the transaction equals zero.
     *
     * @param entries List of ledger entries to validate
     * @throws IllegalArgumentException if entries is null/empty or sum of amounts is non-zero
     */
    public static void validate(List<LedgerEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            throw new IllegalArgumentException("Ledger transaction must contain at least one entry");
        }

        long sum = 0L;
        for (LedgerEntry entry : entries) {
            if (entry == null) {
                throw new IllegalArgumentException("Ledger entry cannot be null");
            }
            sum += entry.getAmount();
        }

        if (sum != 0L) {
            throw new IllegalArgumentException("Double-entry accounting invariant violated: sum of entries must equal 0, but was " + sum);
        }
    }
}
