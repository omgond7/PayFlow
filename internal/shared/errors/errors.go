package errors

import (
	stderrors "errors"
	"fmt"
)

// Code represents a machine-readable domain error code.
type Code string

const (
	CodeNotFound           Code = "NOT_FOUND"
	CodeConflict           Code = "CONFLICT"
	CodeValidation         Code = "VALIDATION_ERROR"
	CodeInternal           Code = "INTERNAL_ERROR"
	CodeUnauthorized       Code = "UNAUTHORIZED"
	CodeIdempotent         Code = "IDEMPOTENT_REPLAY"
	CodeInsufficientFunds  Code = "INSUFFICIENT_FUNDS"
	CodeInvalidTransition  Code = "INVALID_TRANSITION"
)

// AppError is the standard error struct used across all services.
type AppError struct {
	Code    Code
	Message string
	Err     error
}

// Error formats the error message including the domain code.
func (e *AppError) Error() string {
	if e == nil {
		return ""
	}
	if e.Err != nil {
		return fmt.Sprintf("[%s] %s: %v", e.Code, e.Message, e.Err)
	}
	return fmt.Sprintf("[%s] %s", e.Code, e.Message)
}

// Unwrap returns the underlying wrapped error, enabling errors.Is and errors.As.
func (e *AppError) Unwrap() error {
	if e == nil {
		return nil
	}
	return e.Err
}

// New creates a new AppError without a wrapped cause.
func New(code Code, msg string) *AppError {
	return &AppError{
		Code:    code,
		Message: msg,
	}
}

// Wrap creates a new AppError wrapping an existing error.
func Wrap(code Code, msg string, err error) *AppError {
	return &AppError{
		Code:    code,
		Message: msg,
		Err:     err,
	}
}

// IsCode checks whether the error (or any error in its chain) is an AppError with the given Code.
func IsCode(err error, code Code) bool {
	if err == nil {
		return false
	}
	var appErr *AppError
	if stderrors.As(err, &appErr) {
		return appErr.Code == code
	}
	return false
}

// Shortcut constructors

// NotFound creates a NOT_FOUND error.
func NotFound(msg string) *AppError {
	return New(CodeNotFound, msg)
}

// Conflict creates a CONFLICT error.
func Conflict(msg string) *AppError {
	return New(CodeConflict, msg)
}

// Validation creates a VALIDATION_ERROR.
func Validation(msg string) *AppError {
	return New(CodeValidation, msg)
}

// Internal creates an INTERNAL_ERROR wrapping a cause.
func Internal(msg string, err error) *AppError {
	return Wrap(CodeInternal, msg, err)
}

// Unauthorized creates an UNAUTHORIZED error.
func Unauthorized(msg string) *AppError {
	return New(CodeUnauthorized, msg)
}

// Idempotent creates an IDEMPOTENT_REPLAY indicator error.
func Idempotent(msg string) *AppError {
	return New(CodeIdempotent, msg)
}

// InsufficientFunds creates an INSUFFICIENT_FUNDS error.
func InsufficientFunds(msg string) *AppError {
	return New(CodeInsufficientFunds, msg)
}

// InvalidTransition creates an INVALID_TRANSITION error.
func InvalidTransition(from, to string) *AppError {
	return New(CodeInvalidTransition, fmt.Sprintf("cannot transition from %s to %s", from, to))
}
