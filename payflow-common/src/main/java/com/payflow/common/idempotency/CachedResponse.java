package com.payflow.common.idempotency;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;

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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CachedResponse that)) return false;
        return statusCode == that.statusCode &&
                Arrays.equals(body, that.body) &&
                Objects.equals(createdAt, that.createdAt);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(statusCode, createdAt);
        result = 31 * result + Arrays.hashCode(body);
        return result;
    }
}

