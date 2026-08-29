package com.payflow.payment.domain;

/**
 * Events that trigger state transitions in the Payment State Machine.
 */
public enum PaymentEvent {
    VALIDATE,
    PASS_VALIDATION,
    HOLD_FUNDS,
    DEBIT,
    CREDIT,
    CONFIRM,
    FAIL,
    START_COMPENSATION,
    COMPENSATED
}
