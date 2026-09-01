package com.payflow.gateway.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

/**
 * Standard RFC 7807-compatible error response object.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponseDto(
        String code,
        String message,
        Instant timestamp,
        Map<String, String> details
) {
    public ErrorResponseDto(String code, String message) {
        this(code, message, Instant.now(), null);
    }

    public ErrorResponseDto(String code, String message, Map<String, String> details) {
        this(code, message, Instant.now(), details);
    }
}
