package com.payflow.common.error;

/**
 * Standard domain exception class used across all PayFlow microservices.
 * Encapsulates a machine-readable ErrorCode, human-readable message, and optional cause.
 */
public class PayFlowException extends RuntimeException {

    private final ErrorCode code;

    public PayFlowException(ErrorCode code, String message) {
        super(message);
        this.code = code != null ? code : ErrorCode.INTERNAL_ERROR;
    }

    public PayFlowException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = code != null ? code : ErrorCode.INTERNAL_ERROR;
    }

    public ErrorCode getCode() {
        return code;
    }

    // Static shortcut factory constructors

    public static PayFlowException notFound(String message) {
        return new PayFlowException(ErrorCode.NOT_FOUND, message);
    }

    public static PayFlowException notFoundf(String format, Object... args) {
        return new PayFlowException(ErrorCode.NOT_FOUND, String.format(format, args));
    }

    public static PayFlowException conflict(String message) {
        return new PayFlowException(ErrorCode.CONFLICT, message);
    }

    public static PayFlowException conflictf(String format, Object... args) {
        return new PayFlowException(ErrorCode.CONFLICT, String.format(format, args));
    }

    public static PayFlowException validation(String message) {
        return new PayFlowException(ErrorCode.VALIDATION_ERROR, message);
    }

    public static PayFlowException validationf(String format, Object... args) {
        return new PayFlowException(ErrorCode.VALIDATION_ERROR, String.format(format, args));
    }

    public static PayFlowException internal(String message) {
        return new PayFlowException(ErrorCode.INTERNAL_ERROR, message);
    }

    public static PayFlowException internal(String message, Throwable cause) {
        return new PayFlowException(ErrorCode.INTERNAL_ERROR, message, cause);
    }

    public static PayFlowException internalf(Throwable cause, String format, Object... args) {
        return new PayFlowException(ErrorCode.INTERNAL_ERROR, String.format(format, args), cause);
    }

    public static PayFlowException unauthorized(String message) {
        return new PayFlowException(ErrorCode.UNAUTHORIZED, message);
    }

    public static PayFlowException idempotent(String message) {
        return new PayFlowException(ErrorCode.IDEMPOTENT_REPLAY, message);
    }

    public static PayFlowException insufficientFunds(String message) {
        return new PayFlowException(ErrorCode.INSUFFICIENT_FUNDS, message);
    }

    public static PayFlowException invalidTransition(String from, String to) {
        return new PayFlowException(ErrorCode.INVALID_TRANSITION,
                String.format("cannot transition from %s to %s", from, to));
    }

    /**
     * Checks whether the given exception (or any in its cause chain) is a PayFlowException with the specified ErrorCode.
     *
     * @param ex   The exception to check
     * @param code The ErrorCode to match
     * @return true if matching, false otherwise
     */
    public static boolean isCode(Throwable ex, ErrorCode code) {
        if (ex == null || code == null) {
            return false;
        }
        Throwable current = ex;
        while (current != null) {
            if (current instanceof PayFlowException pfe && pfe.getCode() == code) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
