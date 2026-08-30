package com.payflow.payment.domain;

/**
 * Execution status for individual Saga steps.
 */
public enum StepStatus {
    PENDING,
    EXECUTING,
    COMPLETED,
    FAILED,
    COMPENSATING,
    COMPENSATED
}
