package com.payflow.common.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SuppressWarnings("null")
class MetricsConfigTest {

    private MeterRegistry registry;
    private MetricsConfig metricsConfig;
    private MetricsConfig.PayflowMetrics payflowMetrics;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        metricsConfig = new MetricsConfig();
        payflowMetrics = metricsConfig.payflowMetrics(registry);
    }

    @Test
    void testActiveSagasGauge() {
        Gauge gauge = registry.find(MetricsConfig.METRIC_ACTIVE_SAGAS).gauge();
        assertThat(gauge).isNotNull();
        assertThat(gauge.value()).isEqualTo(0.0);

        payflowMetrics.incrementActiveSagas();
        payflowMetrics.incrementActiveSagas();
        assertThat(gauge.value()).isEqualTo(2.0);
        assertThat(payflowMetrics.getActiveSagas()).isEqualTo(2);

        payflowMetrics.decrementActiveSagas();
        assertThat(gauge.value()).isEqualTo(1.0);
        assertThat(payflowMetrics.getActiveSagas()).isEqualTo(1);
    }

    @Test
    void testRecordRequest() {
        payflowMetrics.recordRequest("payment-service", "createPayment", "SUCCESS", Duration.ofMillis(150));

        Timer timer = registry.find(MetricsConfig.METRIC_REQUEST_DURATION)
                .tag("service", "payment-service")
                .tag("method", "createPayment")
                .tag("status", "SUCCESS")
                .timer();
        assertThat(timer).isNotNull();
        assertThat(timer.count()).isEqualTo(1);
        assertThat(timer.totalTime(TimeUnit.MILLISECONDS)).isGreaterThanOrEqualTo(140);

        Counter counter = registry.find(MetricsConfig.METRIC_REQUEST_TOTAL)
                .tag("service", "payment-service")
                .tag("method", "createPayment")
                .tag("status", "SUCCESS")
                .counter();
        assertThat(counter).isNotNull();
        assertThat(counter.count()).isEqualTo(1.0);
    }

    @Test
    void testRecordSagaStep() {
        payflowMetrics.recordSagaStep("HOLD_FUNDS", "COMPLETED", Duration.ofMillis(50));

        Timer timer = registry.find(MetricsConfig.METRIC_SAGA_STEP_DURATION)
                .tag("step", "HOLD_FUNDS")
                .tag("status", "COMPLETED")
                .timer();
        assertThat(timer).isNotNull();
        assertThat(timer.count()).isEqualTo(1);
    }

    @Test
    void testLedgerEntryCounter() {
        Counter counter = registry.find(MetricsConfig.METRIC_LEDGER_ENTRY_TOTAL).counter();
        assertThat(counter).isNotNull();
        assertThat(counter.count()).isEqualTo(0.0);

        payflowMetrics.incrementLedgerEntries();
        payflowMetrics.incrementLedgerEntries();
        assertThat(counter.count()).isEqualTo(2.0);
    }
}
