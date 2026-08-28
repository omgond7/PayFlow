package com.payflow.common.resilience;

import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.springframework.context.annotation.Configuration;

/**
 * Central configuration and documentation for Resilience4j resilience patterns in PayFlow.
 * <p>
 * This configuration leverages Resilience4j Spring Boot starters and Spring AOP to provide declarative
 * and programmatic fault-tolerance capabilities across all PayFlow microservices:
 * <ul>
 *   <li><b>Circuit Breaker:</b> Prevents cascading failures by tripping when downstream error thresholds exceed limits.
 *       Usage: {@code @CircuitBreaker(name = "accountService", fallbackMethod = "fallbackMethod")}</li>
 *   <li><b>Retry:</b> Transparently retries transient operations with exponential backoff.
 *       Usage: {@code @Retry(name = "default")}</li>
 *   <li><b>Bulkhead:</b> Limits concurrent executions to isolate critical resources and prevent resource starvation.
 *       Usage: {@code @Bulkhead(name = "default")}</li>
 * </ul>
 */
@Configuration
public class ResilienceConfig {

    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final RetryRegistry retryRegistry;
    private final BulkheadRegistry bulkheadRegistry;

    public ResilienceConfig(
            CircuitBreakerRegistry circuitBreakerRegistry,
            RetryRegistry retryRegistry,
            BulkheadRegistry bulkheadRegistry) {
        this.circuitBreakerRegistry = circuitBreakerRegistry;
        this.retryRegistry = retryRegistry;
        this.bulkheadRegistry = bulkheadRegistry;
    }

    public CircuitBreakerRegistry getCircuitBreakerRegistry() {
        return circuitBreakerRegistry;
    }

    public RetryRegistry getRetryRegistry() {
        return retryRegistry;
    }

    public BulkheadRegistry getBulkheadRegistry() {
        return bulkheadRegistry;
    }
}
