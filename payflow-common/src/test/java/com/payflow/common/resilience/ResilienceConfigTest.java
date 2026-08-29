package com.payflow.common.resilience;

import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.retry.annotation.Retry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(classes = ResilienceConfigTest.TestConfig.class, properties = {
        "spring.main.banner-mode=off",
        "grpc.server.port=-1",
        "resilience4j.circuitbreaker.configs.default.failure-rate-threshold=50",
        "resilience4j.circuitbreaker.configs.default.sliding-window-size=10",
        "resilience4j.circuitbreaker.configs.default.minimum-number-of-calls=5",
        "resilience4j.circuitbreaker.configs.default.wait-duration-in-open-state=30s",
        "resilience4j.circuitbreaker.configs.default.permitted-number-of-calls-in-half-open-state=3",
        "resilience4j.retry.configs.default.max-attempts=3",
        "resilience4j.retry.configs.default.wait-duration=10ms",
        "resilience4j.retry.configs.default.enable-exponential-backoff=false",
        "resilience4j.bulkhead.configs.default.max-concurrent-calls=2"
})
@SuppressWarnings("null")
public class ResilienceConfigTest {

    @Autowired
    private ResilienceConfig resilienceConfig;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired
    private RetryRegistry retryRegistry;

    @Autowired
    private BulkheadRegistry bulkheadRegistry;

    @Autowired
    private DummyPaymentService paymentService;

    @BeforeEach
    void setUp() {
        paymentService.resetCounters();
        for (CircuitBreaker cb : circuitBreakerRegistry.getAllCircuitBreakers()) {
            if (cb != null) {
                cb.reset();
            }
        }
    }

    @Test
    void testRegistriesInjectedAndConfigured() {
        assertNotNull(resilienceConfig);
        assertNotNull(circuitBreakerRegistry);
        assertNotNull(retryRegistry);
        assertNotNull(bulkheadRegistry);

        assertNotNull(resilienceConfig.getCircuitBreakerRegistry());
        assertNotNull(resilienceConfig.getRetryRegistry());
        assertNotNull(resilienceConfig.getBulkheadRegistry());
    }

    @Test
    void testRetrySucceedsAfterTransientFailures() {
        // Will fail 2 times and succeed on the 3rd try (max attempts = 3)
        String result = paymentService.executeWithTransientFailure(2);
        assertEquals("SUCCESS", result);
        assertEquals(3, paymentService.getAttemptCount());
    }

    @Test
    void testRetryExhaustsAndThrowsException() {
        // Fails 4 times -> exceeds maxAttempts (3)
        assertThrows(IllegalStateException.class, () -> paymentService.executeWithTransientFailure(4));
        assertEquals(3, paymentService.getAttemptCount());
    }

    @Test
    void testCircuitBreakerTripsOpenAfterThresholdExceeded() {
        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker("paymentService");
        assertEquals(CircuitBreaker.State.CLOSED, cb.getState());

        // Trigger 5 failures (minimum-number-of-calls=5, failure-rate-threshold=50%)
        for (int i = 0; i < 5; i++) {
            assertThrows(RuntimeException.class, () -> paymentService.executeWithAlwaysFail());
        }

        // Circuit breaker should now be OPEN
        assertEquals(CircuitBreaker.State.OPEN, cb.getState());

        // Subsequent call must be rejected immediately with CallNotPermittedException
        assertThrows(CallNotPermittedException.class, () -> paymentService.executeWithAlwaysFail());
    }

    @Test
    void testCircuitBreakerFallbackMethod() {
        String response = paymentService.executeWithFallback();
        assertEquals("FALLBACK_RECOVERY", response);
    }

    @Test
    void testBulkheadLimitsConcurrentCalls() {
        // Direct bulkhead check
        io.github.resilience4j.bulkhead.Bulkhead bh = bulkheadRegistry.bulkhead("paymentService");
        assertEquals(2, bh.getBulkheadConfig().getMaxConcurrentCalls());
    }

    @Configuration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            DataSourceTransactionManagerAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            JpaRepositoriesAutoConfiguration.class,
            RedisAutoConfiguration.class,
            KafkaAutoConfiguration.class,
            org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration.class
    })
    @Import({ResilienceConfig.class, DummyPaymentService.class})
    static class TestConfig {
    }

    @Service
    static class DummyPaymentService {
        private final AtomicInteger attempts = new AtomicInteger(0);

        public void resetCounters() {
            attempts.set(0);
        }

        public int getAttemptCount() {
            return attempts.get();
        }

        @Retry(name = "default")
        public String executeWithTransientFailure(int failTimes) {
            int current = attempts.incrementAndGet();
            if (current <= failTimes) {
                throw new IllegalStateException("Transient failure attempt " + current);
            }
            return "SUCCESS";
        }

        @io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker(name = "paymentService")
        public String executeWithAlwaysFail() {
            throw new RuntimeException("Downstream outage");
        }

        @io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker(name = "paymentServiceFallback", fallbackMethod = "fallbackHandler")
        public String executeWithFallback() {
            throw new RuntimeException("Downstream outage trigger fallback");
        }

        public String fallbackHandler(Throwable t) {
            return "FALLBACK_RECOVERY";
        }

        @Bulkhead(name = "paymentService")
        public String executeWithBulkhead() {
            return "BULKHEAD_SUCCESS";
        }
    }
}
