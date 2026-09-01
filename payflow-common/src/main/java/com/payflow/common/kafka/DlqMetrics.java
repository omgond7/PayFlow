package com.payflow.common.kafka;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

/**
 * Micrometer metric binder exposing real-time dead letter queue count to Prometheus.
 */
@Component
@ConditionalOnClass(MeterRegistry.class)
@ConditionalOnBean(DlqService.class)
@SuppressWarnings("null")
public class DlqMetrics implements MeterBinder {

    public static final String METRIC_DLQ_UNPROCESSED_COUNT = "payflow.dlq.unprocessed.count";

    private final DlqService dlqService;

    @Autowired
    public DlqMetrics(DlqService dlqService) {
        this.dlqService = dlqService;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        if (dlqService != null) {
            Gauge.builder(METRIC_DLQ_UNPROCESSED_COUNT, dlqService, DlqService::countUnprocessed)
                    .description("Current number of unprocessed poison-pill messages in the dead letter queue")
                    .register(registry);
        }
    }
}
