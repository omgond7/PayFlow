package com.payflow.common.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@SuppressWarnings("null")
public class IdempotencyManagerTest {

    private ValueOperations<String, String> valueOperations;
    private ObjectMapper objectMapper;
    private IdempotencyManager idempotencyManager;

    private final Map<String, String> inMemoryRedis = new HashMap<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        inMemoryRedis.clear();
        valueOperations = Mockito.mock(ValueOperations.class);
        objectMapper = JsonMapper.builder().findAndAddModules().build();

        // Simulate opsForValue().get(key)
        when(valueOperations.get(anyString())).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            return inMemoryRedis.get(key);
        });

        // Simulate opsForValue().setIfAbsent(key, value, duration)
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            String value = invocation.getArgument(1);
            if (inMemoryRedis.containsKey(key)) {
                return false;
            }
            inMemoryRedis.put(key, value);
            return true;
        });

        StringRedisTemplate redisTemplate = new StringRedisTemplate() {
            @Override
            public ValueOperations<String, String> opsForValue() {
                return valueOperations;
            }

            @Override
            public Boolean delete(String key) {
                return inMemoryRedis.remove(key) != null;
            }

            @Override
            @SuppressWarnings("unchecked")
            public <T> T execute(org.springframework.data.redis.core.script.RedisScript<T> script, java.util.List<String> keys, Object... args) {
                String key = keys.get(0);
                String expectedVal = (String) args[0];
                String actualVal = inMemoryRedis.get(key);
                if (expectedVal != null && expectedVal.equals(actualVal)) {
                    inMemoryRedis.remove(key);
                    return (T) Long.valueOf(1L);
                }
                return (T) Long.valueOf(0L);
            }
        };

        idempotencyManager = new IdempotencyManager(redisTemplate, objectMapper, Duration.ofHours(24));
    }

    @Test
    void testCheckReturnsEmptyForNonExistentKey() {
        Optional<CachedResponse> result = idempotencyManager.check("non-existent-key");
        assertTrue(result.isEmpty());
    }

    @Test
    void testCheckReturnsEmptyForNullOrBlankKey() {
        assertTrue(idempotencyManager.check(null).isEmpty());
        assertTrue(idempotencyManager.check("   ").isEmpty());
    }

    @Test
    void testStoreThenCheckReturnsStoredResponse() {
        String key = "payment-req-12345";
        byte[] payload = "{\"status\":\"CONFIRMED\",\"id\":\"pay-999\"}".getBytes(StandardCharsets.UTF_8);
        Instant now = Instant.now();
        CachedResponse original = new CachedResponse(200, payload, now);

        boolean stored = idempotencyManager.store(key, original);
        assertTrue(stored, "First store should succeed");

        Optional<CachedResponse> fetchedOpt = idempotencyManager.check(key);
        assertTrue(fetchedOpt.isPresent(), "Cached response should be present");

        CachedResponse fetched = fetchedOpt.get();
        assertEquals(200, fetched.statusCode());
        assertArrayEquals(payload, fetched.body());
        assertEquals(now.toEpochMilli(), fetched.createdAt().toEpochMilli());
    }

    @Test
    void testStoreWhenKeyAlreadyExistsReturnsFalse() {
        String key = "payment-req-dup";
        CachedResponse first = new CachedResponse(201, "first".getBytes(StandardCharsets.UTF_8), Instant.now());
        CachedResponse second = new CachedResponse(400, "second".getBytes(StandardCharsets.UTF_8), Instant.now());

        assertTrue(idempotencyManager.store(key, first));
        assertFalse(idempotencyManager.store(key, second), "Second store with same key must return false (SET NX)");
    }

    @Test
    void testLockReturnsTrueFirstCallFalseSecondCall() {
        String key = "transfer-lock-1";

        boolean firstLock = idempotencyManager.lock(key);
        assertTrue(firstLock, "First lock attempt must succeed");

        boolean secondLock = idempotencyManager.lock(key);
        assertFalse(secondLock, "Concurrent lock attempt on same key must fail");
    }

    @Test
    void testUnlockThenLockReturnsTrueAgain() {
        String key = "transfer-lock-2";

        assertTrue(idempotencyManager.lock(key));
        assertFalse(idempotencyManager.lock(key));

        boolean unlocked = idempotencyManager.unlock(key);
        assertTrue(unlocked, "Unlock should remove lock key");

        boolean relocked = idempotencyManager.lock(key);
        assertTrue(relocked, "Re-locking after unlock must succeed");
    }

    @Test
    void testLockAndUnlockWithNullOrBlank() {
        assertFalse(idempotencyManager.lock(null));
        assertFalse(idempotencyManager.lock(""));
        assertFalse(idempotencyManager.unlock(null));
        assertFalse(idempotencyManager.unlock(""));
    }

    @Test
    void testFencingTokenLockAndUnlock() {
        String key = "fencing-transfer-key";
        String tokenA = "token-instance-A";
        String tokenB = "token-instance-B";

        assertTrue(idempotencyManager.lock(key, tokenA));
        assertFalse(idempotencyManager.lock(key, tokenB), "Token B must not acquire lock held by Token A");

        // Unlock with mismatched token returns false
        assertFalse(idempotencyManager.unlock(key, tokenB), "Mismatched token B must not release Token A's lock");

        // Unlock with matching token returns true
        assertTrue(idempotencyManager.unlock(key, tokenA), "Matching token A must release lock");

        // Now Token B can acquire
        assertTrue(idempotencyManager.lock(key, tokenB));
    }
}
