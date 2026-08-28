package com.payflow.common.observability;

import com.payflow.common.config.PayflowProperties;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.exporter.otlp.trace.OtlpGrpcSpanExporter;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * OpenTelemetry Tracing configuration exporting distributed traces to Jaeger via OTLP gRPC.
 */
@Configuration
@ConditionalOnClass(OtlpGrpcSpanExporter.class)
@EnableConfigurationProperties(PayflowProperties.class)
@SuppressWarnings("null")
public class TracingConfig {

    @Bean
    @ConditionalOnMissingBean
    public Resource otelResource(@Value("${spring.application.name:payflow}") String applicationName) {
        return Resource.getDefault()
                .merge(Resource.create(Attributes.of(
                        AttributeKey.stringKey("service.name"), applicationName
                )));
    }

    @Bean
    @ConditionalOnMissingBean
    public OtlpGrpcSpanExporter otlpGrpcSpanExporter(PayflowProperties properties) {
        String endpoint = properties.getJaeger().getEndpoint();
        if (!endpoint.startsWith("http://") && !endpoint.startsWith("https://")) {
            endpoint = "http://" + endpoint;
        }

        return OtlpGrpcSpanExporter.builder()
                .setEndpoint(endpoint)
                .setTimeout(Duration.ofSeconds(3))
                .build();
    }

    @Bean
    @org.springframework.context.annotation.Primary
    @ConditionalOnMissingBean
    public SpanProcessor payflowSpanProcessor(OtlpGrpcSpanExporter spanExporter) {
        return BatchSpanProcessor.builder(spanExporter).build();
    }
}
