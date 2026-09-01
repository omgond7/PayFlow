package com.payflow.reconciler.domain;

/**
 * Domain exception thrown when reconciliation audit execution encounters an unrecoverable failure.
 */
public class ReconciliationException extends RuntimeException {

    public ReconciliationException(String message) {
        super(message);
    }

    public ReconciliationException(String message, Throwable cause) {
        super(message, cause);
    }
}
