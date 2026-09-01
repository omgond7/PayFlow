package com.payflow.gateway.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.payflow.common.kafka.DlqMessage;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DlqMessageResponseDto(
        Long id,
        String topic,
        String msgKey,
        String payload,
        String errorMsg,
        Instant createdAt,
        Instant reprocessedAt,
        boolean reprocessed
) {
    public static DlqMessageResponseDto from(DlqMessage msg) {
        return new DlqMessageResponseDto(
                msg.id(),
                msg.topic(),
                msg.msgKey(),
                msg.payload(),
                msg.errorMsg(),
                msg.createdAt(),
                msg.reprocessedAt(),
                msg.isReprocessed()
        );
    }
}
