package com.payflow.common.kafka;

import java.time.Instant;

/**
 * Domain model representation of an entry stored in the {@code dead_letter_queue} table.
 */
public record DlqMessage(
        Long id,
        String topic,
        String msgKey,
        String payload,
        String errorMsg,
        Instant createdAt,
        Instant reprocessedAt
) {
    public boolean isReprocessed() {
        return reprocessedAt != null;
    }
}
