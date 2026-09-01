package com.payflow.gateway.error;

import com.payflow.common.error.PayFlowException;
import com.payflow.gateway.dto.ErrorResponseDto;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.HashMap;
import java.util.Map;

/**
 * Centralized exception translator mapping domain, validation, and gRPC status exceptions
 * into standard HTTP JSON error responses with proper RFC 7807 status codes.
 */
@RestControllerAdvice("com.payflow.gateway")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GatewayExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayExceptionHandler.class);

    /**
     * Translates gRPC StatusRuntimeException into corresponding HTTP responses.
     */
    @ExceptionHandler(StatusRuntimeException.class)
    public ResponseEntity<ErrorResponseDto> handleStatusRuntimeException(StatusRuntimeException ex) {
        Status status = ex.getStatus();
        Status.Code code = status.getCode();
        String description = status.getDescription() != null ? status.getDescription() : ex.getMessage();

        log.warn("gRPC exception encountered in Gateway: code={}, description={}", code, description);

        HttpStatus httpStatus = switch (code) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case ALREADY_EXISTS -> HttpStatus.CONFLICT;
            case INVALID_ARGUMENT -> HttpStatus.BAD_REQUEST;
            case FAILED_PRECONDITION -> HttpStatus.UNPROCESSABLE_ENTITY;
            case UNAUTHENTICATED -> HttpStatus.UNAUTHORIZED;
            case PERMISSION_DENIED -> HttpStatus.FORBIDDEN;
            case DEADLINE_EXCEEDED -> HttpStatus.GATEWAY_TIMEOUT;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case OK -> HttpStatus.OK;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };

        String errorCode = switch (code) {
            case NOT_FOUND -> "NOT_FOUND";
            case ALREADY_EXISTS -> "CONFLICT";
            case INVALID_ARGUMENT -> "VALIDATION_ERROR";
            case FAILED_PRECONDITION -> "INSUFFICIENT_FUNDS_OR_PRECONDITION_FAILED";
            case UNAUTHENTICATED -> "UNAUTHORIZED";
            case PERMISSION_DENIED -> "FORBIDDEN";
            case DEADLINE_EXCEEDED -> "GATEWAY_TIMEOUT";
            case UNAVAILABLE -> "SERVICE_UNAVAILABLE";
            default -> "INTERNAL_ERROR";
        };

        return ResponseEntity.status(httpStatus)
                .body(new ErrorResponseDto(errorCode, description));
    }

    /**
     * Translates internal domain PayFlowException into appropriate HTTP status.
     */
    @ExceptionHandler(PayFlowException.class)
    public ResponseEntity<ErrorResponseDto> handlePayFlowException(PayFlowException ex) {
        log.warn("PayFlow domain exception: code={}, msg={}", ex.getCode(), ex.getMessage());
        HttpStatus status = HttpStatus.valueOf(ex.getCode().getHttpStatus());
        return ResponseEntity.status(status)
                .body(new ErrorResponseDto(ex.getCode().name(), ex.getMessage()));
    }

    /**
     * Handles Jakarta Bean Validation errors on @Valid request bodies.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponseDto> handleValidationException(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.put(error.getField(), error.getDefaultMessage());
        }
        log.warn("Method argument validation failed: {}", fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponseDto("VALIDATION_ERROR", "Request validation failed", fieldErrors));
    }

    /**
     * Handles missing required HTTP headers.
     */
    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ErrorResponseDto> handleMissingHeaderException(MissingRequestHeaderException ex) {
        log.warn("Missing required header: {}", ex.getHeaderName());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponseDto("MISSING_HEADER", "Required header '" + ex.getHeaderName() + "' is missing"));
    }

    /**
     * Handles path variable / parameter format conversion errors.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponseDto> handleTypeMismatchException(MethodArgumentTypeMismatchException ex) {
        String msg = String.format("Parameter '%s' should be of type %s",
                ex.getName(), ex.getRequiredType() != null ? ex.getRequiredType().getSimpleName() : "valid type");
        log.warn("Type mismatch error: {}", msg);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponseDto("INVALID_PARAMETER", msg));
    }

    /**
     * Handles generic illegal arguments.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponseDto> handleIllegalArgumentException(IllegalArgumentException ex) {
        log.warn("Illegal argument: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponseDto("INVALID_ARGUMENT", ex.getMessage()));
    }

    /**
     * Fallback handler for all unexpected server exceptions.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseDto> handleGenericException(Exception ex) {
        log.error("Unhandled exception in API Gateway: ", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponseDto("INTERNAL_ERROR", "An unexpected server error occurred."));
    }
}
