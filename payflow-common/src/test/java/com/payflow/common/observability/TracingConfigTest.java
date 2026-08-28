package com.payflow.common.observability;

import com.payflow.common.config.PayflowProperties;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.exporter.otlp.trace.OtlpGrpcSpanExporter;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SpanProcessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@SuppressWarnings("null")
class TracingConfigTest {

    private TracingConfig tracingConfig;
    private PayflowProperties properties;

    @BeforeEach
    void setUp() {
        tracingConfig = new TracingConfig();
        properties = new PayflowProperties();
    }

    @Test
    void testOtelResource() {
        Resource resource = tracingConfig.otelResource("payflow-payment");
        assertThat(resource).isNotNull();
        assertThat(resource.getAttribute(AttributeKey.stringKey("service.name"))).isEqualTo("payflow-payment");
    }

    @Test
    void testOtlpGrpcSpanExporterCreation() {
        properties.getJaeger().setEndpoint("jaeger.internal:4317");
        OtlpGrpcSpanExporter exporter = tracingConfig.otlpGrpcSpanExporter(properties);
        assertThat(exporter).isNotNull();
    }

    @Test
    void testOtlpGrpcSpanExporterWithHttpPrefix() {
        properties.getJaeger().setEndpoint("http://localhost:4317");
        OtlpGrpcSpanExporter exporter = tracingConfig.otlpGrpcSpanExporter(properties);
        assertThat(exporter).isNotNull();
    }

    @Test
    void testOtelSpanProcessor() {
        OtlpGrpcSpanExporter exporter = tracingConfig.otlpGrpcSpanExporter(properties);
        SpanProcessor processor = tracingConfig.payflowSpanProcessor(exporter);
        assertThat(processor).isNotNull();
    }
}
