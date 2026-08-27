package com.payflow.common.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Prometheus and Micrometer metrics configuration for PayFlow services.
 * Provides custom business and operational metrics for payments, sagas, and ledger entries.
 */
@Configuration
@ConditionalOnClass(MeterRegistry.class)
@SuppressWarnings("null")
public class MetricsConfig {

    public static final String METRIC_REQUEST_DURATION = "payflow.request.duration";
    public static final String METRIC_REQUEST_TOTAL = "payflow.request.total";
    public static final String METRIC_ACTIVE_SAGAS = "payflow.active.sagas";
    public static final String METRIC_SAGA_STEP_DURATION = "payflow.saga.step.duration";
    public static final String METRIC_LEDGER_ENTRY_TOTAL = "payflow.ledger.entry.total";

    @Bean
    @ConditionalOnMissingBean
    public MeterRegistryCustomizer<MeterRegistry> metricsCommonTags() {
        return registry -> registry.config().commonTags("application", "payflow");
    }

    @Bean
    @ConditionalOnMissingBean
    public PayflowMetrics payflowMetrics(MeterRegistry registry) {
        PayflowMetrics metrics = new PayflowMetrics(registry);
        metrics.bindTo(registry);
        return metrics;
    }

    /**
     * Reusable facade for recording PayFlow metrics with zero duplicate registration overhead.
     */
    public static class PayflowMetrics implements MeterBinder {

        private final MeterRegistry registry;
        private final AtomicInteger activeSagasCount = new AtomicInteger(0);
        private volatile Counter ledgerEntryCounter;

        public PayflowMetrics(MeterRegistry registry) {
            this.registry = registry;
        }

        @Override
        public void bindTo(MeterRegistry meterRegistry) {
            Gauge.builder(METRIC_ACTIVE_SAGAS, activeSagasCount, AtomicInteger::get)
                    .description("Current number of active payment sagas")
                    .register(meterRegistry);

            this.ledgerEntryCounter = Counter.builder(METRIC_LEDGER_ENTRY_TOTAL)
                    .description("Total number of ledger entries recorded")
                    .register(meterRegistry);
        }

        /**
         * Records incoming request execution time and status.
         */
        public void recordRequest(String service, String method, String status, Duration duration) {
            Timer.builder(METRIC_REQUEST_DURATION)
                    .description("Duration of service requests")
                    .tags("service", service, "method", method, "status", status)
                    .register(registry)
                    .record(duration.toNanos(), TimeUnit.NANOSECONDS);

            Counter.builder(METRIC_REQUEST_TOTAL)
                    .description("Total number of service requests")
                    .tags("service", service, "method", method, "status", status)
                    .register(registry)
                    .increment();
        }

        /**
         * Increments the active sagas count.
         */
        public int incrementActiveSagas() {
            return activeSagasCount.incrementAndGet();
        }

        /**
         * Decrements the active sagas count.
         */
        public int decrementActiveSagas() {
            return activeSagasCount.decrementAndGet();
        }

        /**
         * Returns the current active sagas count.
         */
        public int getActiveSagas() {
            return activeSagasCount.get();
        }

        /**
         * Records execution time of a saga step.
         */
        public void recordSagaStep(String step, String status, Duration duration) {
            Timer.builder(METRIC_SAGA_STEP_DURATION)
                    .description("Duration of individual saga steps")
                    .tags("step", step, "status", status)
                    .register(registry)
                    .record(duration.toNanos(), TimeUnit.NANOSECONDS);
        }

        /**
         * Increments the ledger entry counter.
         */
        public void incrementLedgerEntries() {
            if (ledgerEntryCounter != null) {
                ledgerEntryCounter.increment();
            } else {
                Counter.builder(METRIC_LEDGER_ENTRY_TOTAL)
                        .register(registry)
                        .increment();
            }
        }
    }
}
