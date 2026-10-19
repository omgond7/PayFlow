package com.payflow.payment.domain;

/**
 * Represents the status lifecycle of a payment in PayFlow.
 */
public enum PaymentStatus {
    CREATED,
    VALIDATING,
    HOLDING,
    DEBITING,
    CREDITING,
    CONFIRMING,
    COMPLETED,
    FAILED,
    COMPENSATING,
    COMPENSATED;

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == COMPENSATED;
    }
}
