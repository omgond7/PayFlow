package com.payflow.gateway.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DlqReprocessResponseDto(
        Long id,
        String status,
        String message,
        Instant reprocessedAt
) {
    public static DlqReprocessResponseDto success(Long id) {
        return new DlqReprocessResponseDto(
                id,
                "REPROCESSED",
                "Dead letter queue message has been successfully replayed to its origin topic",
                Instant.now()
        );
    }
}
