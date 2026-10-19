package com.payflow.common.idempotency;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Encapsulates a cached HTTP/RPC response for idempotent request replays.
 *
 * @param statusCode   the HTTP status code (e.g. 200, 201)
 * @param body         the serialized raw payload bytes
 * @param headers      the HTTP response headers (e.g. Content-Type)
 * @param createdAt    timestamp when the response was generated and stored
 * @param payloadHash  SHA-256 hexadecimal hash of the original request payload for conflict detection
 */
public record CachedResponse(
        int statusCode,
        byte[] body,
        Map<String, List<String>> headers,
        Instant createdAt,
        String payloadHash
) {
    public CachedResponse {
        if (headers == null) {
            headers = Collections.emptyMap();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public CachedResponse(int statusCode, byte[] body, Map<String, List<String>> headers, Instant createdAt) {
        this(statusCode, body, headers, createdAt, null);
    }

    public CachedResponse(int statusCode, byte[] body, Instant createdAt) {
        this(statusCode, body, Collections.emptyMap(), createdAt, null);
    }

    public CachedResponse(int statusCode, byte[] body, Instant createdAt, String payloadHash) {
        this(statusCode, body, Collections.emptyMap(), createdAt, payloadHash);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CachedResponse that)) return false;
        return statusCode == that.statusCode &&
                Arrays.equals(body, that.body) &&
                Objects.equals(headers, that.headers) &&
                Objects.equals(createdAt, that.createdAt) &&
                Objects.equals(payloadHash, that.payloadHash);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(statusCode, headers, createdAt, payloadHash);
        result = 31 * result + Arrays.hashCode(body);
        return result;
    }
}
