package com.payflow.common.idempotency;

import java.time.Instant;

/**
 * Encapsulates a cached HTTP/RPC response for idempotent request replays.
 *
 * @param statusCode the HTTP status code (e.g. 200, 201)
 * @param body       the serialized raw payload bytes
 * @param createdAt  timestamp when the response was generated and stored
 */
public record CachedResponse(
        int statusCode,
        byte[] body,
        Instant createdAt
) {
    public CachedResponse {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
