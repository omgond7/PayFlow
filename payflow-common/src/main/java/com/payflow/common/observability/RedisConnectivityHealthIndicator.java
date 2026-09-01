package com.payflow.common.observability;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Component;

import java.util.Properties;

/**
 * Task 48: Custom HealthIndicator validating Redis cache and lock connectivity.
 */
@Component("redisCache")
@ConditionalOnClass({HealthIndicator.class, RedisConnectionFactory.class})
@ConditionalOnBean(RedisConnectionFactory.class)
public class RedisConnectivityHealthIndicator implements HealthIndicator {

    private static final Logger log = LoggerFactory.getLogger(RedisConnectivityHealthIndicator.class);
    private final RedisConnectionFactory redisConnectionFactory;

    @Autowired
    public RedisConnectivityHealthIndicator(RedisConnectionFactory redisConnectionFactory) {
        this.redisConnectionFactory = redisConnectionFactory;
    }

    @Override
    public Health health() {
        if (redisConnectionFactory == null) {
            return Health.down().withDetail("redis", "NOT_CONFIGURED").build();
        }

        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            String pingResponse = connection.ping();
            if ("PONG".equalsIgnoreCase(pingResponse)) {
                Health.Builder builder = Health.up()
                        .withDetail("cache", "Redis")
                        .withDetail("status", "AVAILABLE")
                        .withDetail("ping", "PONG");

                try {
                    Properties info = connection.serverCommands().info("server");
                    if (info != null && info.containsKey("redis_version")) {
                        builder.withDetail("version", info.getProperty("redis_version"));
                    }
                } catch (Exception ignored) {
                    // INFO command optional
                }

                return builder.build();
            } else {
                return Health.down()
                        .withDetail("cache", "Redis")
                        .withDetail("error", "Unexpected ping response: " + pingResponse)
                        .build();
            }
        } catch (Exception e) {
            log.warn("Redis health check failed: {}", e.getMessage());
            return Health.down()
                    .withDetail("cache", "Redis")
                    .withDetail("error", e.getClass().getSimpleName() + ": " + e.getMessage())
                    .withException(e)
                    .build();
        }
    }
}
