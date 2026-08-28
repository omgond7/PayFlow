package com.payflow.common.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * Distributed Stripe-style Idempotency Manager backed by Redis.
 * <p>
 * Guarantees exactly-once execution semantics by providing:
 * <ul>
 *     <li>Distributed execution locking (prevents concurrent duplicate requests from executing simultaneously)</li>
 *     <li>Atomic caching of generated responses with configurable TTL</li>
 *     <li>Safe deserialization and replay of prior responses</li>
 * </ul>
 */
@Component
@ConditionalOnClass(StringRedisTemplate.class)
@ConditionalOnBean(StringRedisTemplate.class)
@SuppressWarnings("null")
public class IdempotencyManager {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyManager.class);
    private static final String IDEMPOTENCY_PREFIX = "idempotency:";
    private static final String LOCK_PREFIX = "idempotency:lock:";
    private static final Duration DEFAULT_LOCK_TTL = Duration.ofSeconds(30);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Duration ttl;

    @Autowired
    public IdempotencyManager(
            StringRedisTemplate redisTemplate,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Value("${payflow.idempotency.ttl:24h}") Duration ttl) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper != null ? objectMapper : JsonMapper.builder().findAndAddModules().build();
        this.ttl = ttl != null ? ttl : Duration.ofHours(24);
    }

    /**
     * Checks if a cached response exists for the given idempotency key.
     *
     * @param key the client-provided idempotency key
     * @return Optional containing the cached response if present, empty otherwise
     */
    public Optional<CachedResponse> check(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        String fullKey = IDEMPOTENCY_PREFIX + key;
        try {
            String json = redisTemplate.opsForValue().get(fullKey);
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.ofNullable(objectMapper.readValue(json, CachedResponse.class));
        } catch (JsonProcessingException e) {
            log.error("Failed to deserialize CachedResponse for key {}: {}", fullKey, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Stores a response associated with the given idempotency key.
     * Uses atomic SET NX with TTL to prevent overwriting existing keys.
     *
     * @param key      the client-provided idempotency key
     * @param response the response to cache
     * @return true if stored successfully, false if key was already present or on failure
     */
    public boolean store(String key, CachedResponse response) {
        if (key == null || key.isBlank() || response == null) {
            return false;
        }
        String fullKey = IDEMPOTENCY_PREFIX + key;
        try {
            String json = objectMapper.writeValueAsString(response);
            Boolean success = redisTemplate.opsForValue().setIfAbsent(fullKey, json, ttl);
            return Boolean.TRUE.equals(success);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize CachedResponse for key {}: {}", fullKey, e.getMessage());
            return false;
        }
    }

    /**
     * Acquires a distributed lock on the idempotency key for 30 seconds.
     *
     * @param key the client-provided idempotency key
     * @return true if lock was acquired, false if another process holds the lock
     */
    public boolean lock(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        String lockKey = LOCK_PREFIX + key;
        Boolean success = redisTemplate.opsForValue().setIfAbsent(lockKey, "LOCKED", DEFAULT_LOCK_TTL);
        return Boolean.TRUE.equals(success);
    }

    /**
     * Releases the distributed lock on the idempotency key.
     *
     * @param key the client-provided idempotency key
     * @return true if lock was released, false otherwise
     */
    public boolean unlock(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        String lockKey = LOCK_PREFIX + key;
        Boolean deleted = redisTemplate.delete(lockKey);
        return Boolean.TRUE.equals(deleted);
    }
}
