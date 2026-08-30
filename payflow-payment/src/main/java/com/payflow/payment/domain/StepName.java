package com.payflow.payment.domain;

/**
 * Enumeration of distinct orchestration steps in the Payment Saga.
 */
public enum StepName {
    VALIDATE,
    HOLD,
    DEBIT,
    CREDIT,
    CONFIRM
}
