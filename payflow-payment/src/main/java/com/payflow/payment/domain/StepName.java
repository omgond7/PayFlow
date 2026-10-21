package com.payflow.payment.domain;

/**
 * Enumeration of distinct orchestration steps in the Payment Saga.
 */
public enum StepName {
    VALIDATE,
    HOLD,
    /** Debits (captures the hold on) the source account. */
    DEBIT,
    /** Credits the destination account. */
    CREDIT,
    /** Posts the balanced double-entry transaction to the ledger. */
    LEDGER,
    CONFIRM
}
