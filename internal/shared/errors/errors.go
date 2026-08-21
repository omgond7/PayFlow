package errors

import (
	stderrors "errors"
	"fmt"
)

// Code represents a machine-readable domain error code.
type Code string

const (
	CodeNotFound          Code = "NOT_FOUND"
	CodeConflict          Code = "CONFLICT"
	CodeValidation        Code = "VALIDATION_ERROR"
	CodeInternal          Code = "INTERNAL_ERROR"
	CodeUnauthorized      Code = "UNAUTHORIZED"
	CodeIdempotent        Code = "IDEMPOTENT_REPLAY"
	CodeInsufficientFunds Code = "INSUFFICIENT_FUNDS"
	CodeInvalidTransition Code = "INVALID_TRANSITION"
)

// AppError is the standard domain error struct used across all PayFlow microservices.
type AppError struct {
	Code    Code  `json:"code"`
	Message string `json:"message"`
	Err     error  `json:"-"`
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

// Unwrap returns the underlying wrapped error, enabling standard errors.Is and errors.As traversal.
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

// Newf creates a new AppError with formatted message.
func Newf(code Code, format string, args ...any) *AppError {
	return &AppError{
		Code:    code,
		Message: fmt.Sprintf(format, args...),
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

// Wrapf creates a new AppError wrapping an existing error with a formatted message.
func Wrapf(code Code, err error, format string, args ...any) *AppError {
	return &AppError{
		Code:    code,
		Message: fmt.Sprintf(format, args...),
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

// GetCode extracts the domain error code from the error chain, defaulting to CodeInternal for unclassified errors.
func GetCode(err error) Code {
	if err == nil {
		return ""
	}
	var appErr *AppError
	if stderrors.As(err, &appErr) {
		return appErr.Code
	}
	return CodeInternal
}

// Re-exports of standard library functions for ergonomics when importing this package
// so consumers don't need to import both standard errors and shared/errors.

// Is re-exports stderrors.Is.
func Is(err, target error) bool {
	return stderrors.Is(err, target)
}

// As re-exports stderrors.As.
func As(err error, target any) bool {
	return stderrors.As(err, target)
}

// Shortcut constructors

// NotFound creates a NOT_FOUND error.
func NotFound(msg string) *AppError {
	return New(CodeNotFound, msg)
}

// NotFoundf creates a NOT_FOUND error with formatted message.
func NotFoundf(format string, args ...any) *AppError {
	return Newf(CodeNotFound, format, args...)
}

// Conflict creates a CONFLICT error.
func Conflict(msg string) *AppError {
	return New(CodeConflict, msg)
}

// Conflictf creates a CONFLICT error with formatted message.
func Conflictf(format string, args ...any) *AppError {
	return Newf(CodeConflict, format, args...)
}

// Validation creates a VALIDATION_ERROR.
func Validation(msg string) *AppError {
	return New(CodeValidation, msg)
}

// Validationf creates a VALIDATION_ERROR with formatted message.
func Validationf(format string, args ...any) *AppError {
	return Newf(CodeValidation, format, args...)
}

// Internal creates an INTERNAL_ERROR wrapping a cause.
func Internal(msg string, err error) *AppError {
	return Wrap(CodeInternal, msg, err)
}

// Internalf creates an INTERNAL_ERROR wrapping a cause with formatted message.
func Internalf(err error, format string, args ...any) *AppError {
	return Wrapf(CodeInternal, err, format, args...)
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
