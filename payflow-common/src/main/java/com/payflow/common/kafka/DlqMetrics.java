package com.payflow.common.kafka;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

/**
 * Micrometer metric binder exposing real-time dead letter queue count to Prometheus.
 *
 * <p>{@link DlqService} is resolved lazily rather than required via {@code @ConditionalOnBean}:
 * this class is also picked up by component scanning, where that condition is evaluated before
 * auto-configured beans exist and can leave the binder registered without its dependency.
 * Services without a DLQ simply export no gauge.
 */
@Component
@ConditionalOnClass(MeterRegistry.class)
@SuppressWarnings("null")
public class DlqMetrics implements MeterBinder {

    public static final String METRIC_DLQ_UNPROCESSED_COUNT = "payflow.dlq.unprocessed.count";

    private final ObjectProvider<DlqService> dlqServiceProvider;
    private final DlqService dlqService;

    @Autowired
    public DlqMetrics(ObjectProvider<DlqService> dlqServiceProvider) {
        this.dlqServiceProvider = dlqServiceProvider;
        this.dlqService = null;
    }

    public DlqMetrics(DlqService dlqService) {
        this.dlqServiceProvider = null;
        this.dlqService = dlqService;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        DlqService service = dlqService != null ? dlqService
                : (dlqServiceProvider != null ? dlqServiceProvider.getIfAvailable() : null);
        if (service != null) {
            Gauge.builder(METRIC_DLQ_UNPROCESSED_COUNT, service, DlqService::countUnprocessed)
                    .description("Current number of unprocessed poison-pill messages in the dead letter queue")
                    .register(registry);
        }
    }
}
