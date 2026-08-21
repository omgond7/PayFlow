package errors

import (
	stderrors "errors"
	"io"
	"testing"
)

func TestAppErrorImplementsError(t *testing.T) {
	var err error = New(CodeNotFound, "resource not found")
	expected := "[NOT_FOUND] resource not found"
	if err.Error() != expected {
		t.Errorf("expected %q, got %q", expected, err.Error())
	}
}

func TestUnwrapAndErrorsIs(t *testing.T) {
	wrapped := Wrap(CodeInternal, "database connection failed", io.EOF)
	if wrapped.Unwrap() != io.EOF {
		t.Errorf("expected unwrapped error to be io.EOF, got %v", wrapped.Unwrap())
	}

	// Test acceptance criterion: errors.Is(Wrap(CodeInternal, "x", io.EOF), io.EOF) returns true
	testErr := Wrap(CodeInternal, "x", io.EOF)
	if !stderrors.Is(testErr, io.EOF) {
		t.Errorf("expected errors.Is(testErr, io.EOF) to be true")
	}

	// Test re-exported Is helper
	if !Is(testErr, io.EOF) {
		t.Errorf("expected Is(testErr, io.EOF) to be true")
	}

	// Verify formatted string with wrapped error
	expected := "[INTERNAL_ERROR] x: EOF"
	if testErr.Error() != expected {
		t.Errorf("expected %q, got %q", expected, testErr.Error())
	}
}

func TestIsCodeAndGetCode(t *testing.T) {
	err := NotFound("gone")

	// Test acceptance criterion: IsCode(NotFound("gone"), CodeNotFound) returns true
	if !IsCode(err, CodeNotFound) {
		t.Errorf("expected IsCode(err, CodeNotFound) to be true")
	}

	// Test acceptance criterion: IsCode(NotFound("gone"), CodeConflict) returns false
	if IsCode(err, CodeConflict) {
		t.Errorf("expected IsCode(err, CodeConflict) to be false")
	}

	// Test GetCode
	if GetCode(err) != CodeNotFound {
		t.Errorf("expected GetCode(err) to return CodeNotFound, got %s", GetCode(err))
	}

	// Test nil error
	if IsCode(nil, CodeNotFound) {
		t.Errorf("expected IsCode(nil, CodeNotFound) to be false")
	}
	if GetCode(nil) != "" {
		t.Errorf("expected GetCode(nil) to be empty string, got %s", GetCode(nil))
	}

	// Test standard non-AppError
	stdErr := stderrors.New("standard error")
	if IsCode(stdErr, CodeNotFound) {
		t.Errorf("expected IsCode(stdErr, CodeNotFound) to be false")
	}
	if GetCode(stdErr) != CodeInternal {
		t.Errorf("expected GetCode(stdErr) to return CodeInternal, got %s", GetCode(stdErr))
	}
}

func TestFormattedConstructors(t *testing.T) {
	err1 := NotFoundf("user %d not found", 42)
	if err1.Error() != "[NOT_FOUND] user 42 not found" {
		t.Errorf("unexpected error string: %s", err1.Error())
	}

	err2 := Conflictf("resource %s exists", "account_1")
	if err2.Error() != "[CONFLICT] resource account_1 exists" {
		t.Errorf("unexpected error string: %s", err2.Error())
	}

	err3 := Validationf("amount %d must be > 0", -10)
	if err3.Error() != "[VALIDATION_ERROR] amount -10 must be > 0" {
		t.Errorf("unexpected error string: %s", err3.Error())
	}

	err4 := Internalf(io.ErrUnexpectedEOF, "failed to read %s", "stream")
	if err4.Error() != "[INTERNAL_ERROR] failed to read stream: unexpected EOF" {
		t.Errorf("unexpected error string: %s", err4.Error())
	}
}

func TestShortcutConstructors(t *testing.T) {
	tests := []struct {
		name     string
		err      *AppError
		wantCode Code
	}{
		{"NotFound", NotFound("user not found"), CodeNotFound},
		{"Conflict", Conflict("idempotency key exists"), CodeConflict},
		{"Validation", Validation("amount must be > 0"), CodeValidation},
		{"Internal", Internal("redis failed", io.ErrUnexpectedEOF), CodeInternal},
		{"Unauthorized", Unauthorized("invalid token"), CodeUnauthorized},
		{"Idempotent", Idempotent("already processed"), CodeIdempotent},
		{"InsufficientFunds", InsufficientFunds("balance too low"), CodeInsufficientFunds},
		{"InvalidTransition", InvalidTransition("CREATED", "COMPLETED"), CodeInvalidTransition},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if tt.err.Code != tt.wantCode {
				t.Errorf("expected code %s, got %s", tt.wantCode, tt.err.Code)
			}
			if !IsCode(tt.err, tt.wantCode) {
				t.Errorf("expected IsCode to return true for %s", tt.wantCode)
			}
		})
	}
}

func TestInvalidTransitionMessage(t *testing.T) {
	err := InvalidTransition("CREATED", "COMPLETED")
	if err.Code != CodeInvalidTransition {
		t.Errorf("expected CodeInvalidTransition, got %s", err.Code)
	}
	expectedMsg := "cannot transition from CREATED to COMPLETED"
	if err.Message != expectedMsg {
		t.Errorf("expected message %q, got %q", expectedMsg, err.Message)
	}
}

func TestNilAppError(t *testing.T) {
	var err *AppError
	if err.Error() != "" {
		t.Errorf("expected empty string on nil AppError.Error(), got %q", err.Error())
	}
	if err.Unwrap() != nil {
		t.Errorf("expected nil on nil AppError.Unwrap(), got %v", err.Unwrap())
	}
}

func TestAsHelper(t *testing.T) {
	baseErr := NotFound("not found")
	var target *AppError
	if !As(baseErr, &target) {
		t.Fatalf("expected As to succeed")
	}
	if target.Code != CodeNotFound {
		t.Errorf("expected code %s, got %s", CodeNotFound, target.Code)
	}
}
