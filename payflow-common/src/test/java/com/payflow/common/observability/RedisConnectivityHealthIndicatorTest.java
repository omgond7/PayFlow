package com.payflow.common.observability;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class RedisConnectivityHealthIndicatorTest {

    @Mock
    private RedisConnectionFactory redisConnectionFactory;

    @Mock
    private RedisConnection redisConnection;

    @Test
    @DisplayName("health: returns Status.UP when Redis responds PONG")
    void testHealth_WhenRedisIsHealthy() {
        when(redisConnectionFactory.getConnection()).thenReturn(redisConnection);
        when(redisConnection.ping()).thenReturn("PONG");

        RedisConnectivityHealthIndicator indicator = new RedisConnectivityHealthIndicator(redisConnectionFactory);
        Health health = indicator.health();

        assertEquals(Status.UP, health.getStatus());
        assertEquals("Redis", health.getDetails().get("cache"));
        assertEquals("AVAILABLE", health.getDetails().get("status"));
    }

    @Test
    @DisplayName("health: returns Status.DOWN when Redis connection fails")
    void testHealth_WhenRedisFails() {
        when(redisConnectionFactory.getConnection()).thenThrow(new RedisConnectionFailureException("Unable to connect to Redis on localhost:6379"));

        RedisConnectivityHealthIndicator indicator = new RedisConnectivityHealthIndicator(redisConnectionFactory);
        Health health = indicator.health();

        assertEquals(Status.DOWN, health.getStatus());
        assertEquals("Redis", health.getDetails().get("cache"));
        assertNotNull(health.getDetails().get("error"));
    }

    @Test
    @DisplayName("health: returns Status.DOWN when factory is null")
    void testHealth_WhenFactoryIsNull() {
        RedisConnectivityHealthIndicator indicator = new RedisConnectivityHealthIndicator(null);
        Health health = indicator.health();

        assertEquals(Status.DOWN, health.getStatus());
    }
}
