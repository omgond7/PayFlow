package com.payflow.common.error;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Global REST controller advice handling exceptions across PayFlow HTTP endpoints.
 * Maps PayFlowException and standard validation errors to RFC 7807 ProblemDetail responses.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(PayFlowException.class)
    public ResponseEntity<ProblemDetail> handlePayFlowException(PayFlowException ex) {
        ErrorCode errorCode = ex.getCode();
        HttpStatusCode status = HttpStatusCode.valueOf(errorCode.getHttpStatus());

        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, ex.getMessage());
        problemDetail.setTitle(errorCode.name());
        problemDetail.setProperty("code", errorCode.name());
        problemDetail.setProperty("timestamp", Instant.now().toString());

        if (status.is5xxServerError()) {
            log.error("Internal PayFlow domain error: code={}, message={}", errorCode, ex.getMessage(), ex);
        } else {
            log.warn("PayFlow domain exception: code={}, message={}", errorCode, ex.getMessage());
        }

        return ResponseEntity.status(status).body(problemDetail);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidationException(MethodArgumentNotValidException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Validation failed for one or more fields");
        problemDetail.setTitle(ErrorCode.VALIDATION_ERROR.name());
        problemDetail.setProperty("code", ErrorCode.VALIDATION_ERROR.name());
        problemDetail.setProperty("timestamp", Instant.now().toString());

        Map<String, String> fieldErrors = new HashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.put(fieldError.getField(), fieldError.getDefaultMessage());
        }
        problemDetail.setProperty("errors", fieldErrors);

        log.warn("Validation error: {}", fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problemDetail);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleGenericException(Exception ex) {
        log.error("Unhandled unexpected exception occurred", ex);

        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected internal server error occurred");
        problemDetail.setTitle(ErrorCode.INTERNAL_ERROR.name());
        problemDetail.setProperty("code", ErrorCode.INTERNAL_ERROR.name());
        problemDetail.setProperty("timestamp", Instant.now().toString());

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(problemDetail);
    }
}
