package com.payflow.notification.listener;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.payflow.notification.dto.PaymentEventPayload;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Kafka event consumer listening to 'payment.events' topic in the 'notification-group'.
 * Emits structured JSON logs and metrics for payment lifecycle events.
 */
@Component
public class PaymentEventListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventListener.class);

    private final ObjectMapper objectMapper;
    private final MeterRegistry meterRegistry;

    @Autowired
    public PaymentEventListener(
            @Autowired(required = false) ObjectMapper objectMapper,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        this.objectMapper = objectMapper != null ? objectMapper : JsonMapper.builder().findAndAddModules().build();
        this.meterRegistry = meterRegistry;
    }

    /**
     * Consumes payment lifecycle events from Kafka and dispatches structured notifications.
     */
    @KafkaListener(
            topics = "${payflow.kafka.topics.payment-events:payment.events}",
            groupId = "${spring.kafka.consumer.group-id:notification-group}"
    )
    public void onPaymentEvent(
            @Payload Object rawPayload,
            @Header(name = KafkaHeaders.RECEIVED_TOPIC, required = false) String topic,
            @Header(name = KafkaHeaders.RECEIVED_PARTITION, required = false) Integer partition,
            @Header(name = KafkaHeaders.OFFSET, required = false) Long offset,
            @Header(name = KafkaHeaders.RECEIVED_KEY, required = false) String messageKey) {

        log.debug("Received event from topic={}, partition={}, offset={}, key={}", topic, partition, offset, messageKey);

        PaymentEventPayload event;
        try {
            event = parsePayload(rawPayload);
        } catch (Exception e) {
            log.error("Failed to parse payment event payload from Kafka (topic={}, partition={}, offset={}): {}",
                    topic, partition, offset, e.getMessage(), e);
            recordErrorMetric("parse_error");
            return;
        }

        String eventType = event.getEffectiveEventType();
        String paymentId = event.getEffectivePaymentId();
        Long amount = event.getEffectiveAmount();
        String currency = event.getEffectiveCurrency();
        String errorMessage = event.getEffectiveErrorMessage();

        recordReceivedMetric(eventType);

        switch (eventType) {
            case "payment.completed", "payment.status.completed" -> {
                log.info("[NOTIFICATION: PAYMENT COMPLETED] Payment ID: {}, Amount: {} {}, Idempotency Key: {}. Customer receipt notification dispatched successfully.",
                        paymentId, amount, currency, event.idempotencyKey());
                recordSentMetric(eventType, "SUCCESS");
            }
            case "payment.failed", "payment.status.failed" -> {
                log.warn("[NOTIFICATION: PAYMENT FAILED] Payment ID: {}, Reason: {}, Idempotency Key: {}. Customer alert notification dispatched.",
                        paymentId, errorMessage, event.idempotencyKey());
                recordSentMetric(eventType, "FAILED");
            }
            case "payment.compensated", "payment.status.compensated" -> {
                log.info("[NOTIFICATION: PAYMENT COMPENSATED] Payment ID: {}, Refund Amount: {} {}. Customer refund notification dispatched.",
                        paymentId, amount, currency);
                recordSentMetric(eventType, "REFUNDED");
            }
            case "payment.saga.start", "payment.created", "payment.status.created" -> {
                log.info("[NOTIFICATION: PAYMENT INITIATED] Payment ID: {}, Amount: {} {}, Source: {}, Destination: {}. Processing started.",
                        paymentId, amount, currency, event.sourceAccountId(), event.destAccountId());
                recordSentMetric(eventType, "INITIATED");
            }
            default -> {
                log.info("[NOTIFICATION: GENERIC EVENT] Event: {}, Payment ID: {}, Amount: {} {}, Status: {}.",
                        eventType, paymentId, amount, currency, event.status());
                recordSentMetric(eventType, "PROCESSED");
            }
        }
    }

    private PaymentEventPayload parsePayload(Object rawPayload) throws Exception {
        if (rawPayload instanceof ConsumerRecord<?, ?> record) {
            // With a bare Object parameter Spring Kafka passes the whole record, not its value.
            return parsePayload(record.value());
        } else if (rawPayload instanceof PaymentEventPayload payload) {
            return payload;
        } else if (rawPayload instanceof byte[] bytes) {
            return objectMapper.readValue(new String(bytes, StandardCharsets.UTF_8), PaymentEventPayload.class);
        } else if (rawPayload instanceof String str) {
            return objectMapper.readValue(str, PaymentEventPayload.class);
        } else {
            return objectMapper.convertValue(rawPayload, PaymentEventPayload.class);
        }
    }

    private void recordReceivedMetric(String eventType) {
        if (meterRegistry != null) {
            Counter.builder("payflow.notifications.received.total")
                    .tag("event_type", eventType != null ? eventType : "unknown")
                    .description("Total number of payment events received by notification listener")
                    .register(meterRegistry)
                    .increment();
        }
    }

    private void recordSentMetric(String eventType, String status) {
        if (meterRegistry != null) {
            Counter.builder("payflow.notifications.sent.total")
                    .tag("event_type", eventType != null ? eventType : "unknown")
                    .tag("status", status)
                    .description("Total number of notifications successfully emitted")
                    .register(meterRegistry)
                    .increment();
        }
    }

    private void recordErrorMetric(String errorType) {
        if (meterRegistry != null) {
            Counter.builder("payflow.notifications.error.total")
                    .tag("error_type", errorType)
                    .description("Total number of notification processing errors")
                    .register(meterRegistry)
                    .increment();
        }
    }
}
