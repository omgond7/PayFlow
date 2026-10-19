package com.payflow.reconciler.domain;

/**
 * Enumeration of discrepancy categories identified during the reconciliation audit.
 */
public enum MismatchType {
    /**
     * A completed payment has no associated ledger transaction record.
     */
    MISSING_LEDGER_TRANSACTION,

    /**
     * A ledger transaction exists for the completed payment, but has no ledger entries.
     */
    EMPTY_LEDGER_ENTRIES,

    /**
     * The sum of debits and credits in the ledger entries does not equal zero (double-entry violation).
     */
    UNBALANCED_LEDGER_ENTRIES,

    /**
     * The debit entry amount for the source account does not match the payment amount.
     */
    DEBIT_AMOUNT_MISMATCH,

    /**
     * The credit entry amount for the destination account does not match the payment amount.
     */
    CREDIT_AMOUNT_MISMATCH,

    /**
     * A completed payment has no corresponding published outbox event.
     */
    MISSING_OUTBOX_EVENT,

    /**
     * Multiple ledger transactions exist for a single completed payment.
     */
    DUPLICATE_LEDGER_TRANSACTION
}
