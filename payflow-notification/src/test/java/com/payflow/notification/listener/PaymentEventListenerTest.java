package com.payflow.notification.listener;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

public class PaymentEventListenerTest {

    private ObjectMapper objectMapper;
    private MeterRegistry meterRegistry;
    private PaymentEventListener listener;

    @BeforeEach
    void setUp() {
        objectMapper = JsonMapper.builder().findAndAddModules().build();
        meterRegistry = new SimpleMeterRegistry();
        listener = new PaymentEventListener(objectMapper, meterRegistry);
    }

    @Test
    @DisplayName("Consume payment.completed event successfully")
    void testOnPaymentCompleted() {
        String json = """
                {
                    "paymentId": "550e8400-e29b-41d4-a716-446655440000",
                    "idempotencyKey": "idem-key-100",
                    "sourceAccountId": "11111111-1111-1111-1111-111111111111",
                    "destAccountId": "22222222-2222-2222-2222-222222222222",
                    "amount": 2500,
                    "currency": "INR",
                    "status": "COMPLETED",
                    "eventType": "payment.completed"
                }
                """;

        assertDoesNotThrow(() -> listener.onPaymentEvent(json, "payment.events", 0, 10L, "idem-key-100"));

        assertEquals(1.0, meterRegistry.get("payflow.notifications.received.total")
                .tag("event_type", "payment.completed")
                .counter().count());
        assertEquals(1.0, meterRegistry.get("payflow.notifications.sent.total")
                .tag("event_type", "payment.completed")
                .tag("status", "SUCCESS")
                .counter().count());
    }

    @Test
    @DisplayName("Consume payment.failed event successfully")
    void testOnPaymentFailed() {
        String json = """
                {
                    "paymentId": "550e8400-e29b-41d4-a716-446655440001",
                    "idempotencyKey": "idem-key-101",
                    "amount": 5000,
                    "currency": "INR",
                    "status": "FAILED",
                    "eventType": "payment.failed",
                    "errorMessage": "Insufficient funds in source account"
                }
                """;

        assertDoesNotThrow(() -> listener.onPaymentEvent(json, "payment.events", 0, 11L, "idem-key-101"));

        assertEquals(1.0, meterRegistry.get("payflow.notifications.received.total")
                .tag("event_type", "payment.failed")
                .counter().count());
        assertEquals(1.0, meterRegistry.get("payflow.notifications.sent.total")
                .tag("event_type", "payment.failed")
                .tag("status", "FAILED")
                .counter().count());
    }

    @Test
    @DisplayName("Consume payment.compensated event successfully")
    void testOnPaymentCompensated() {
        String json = """
                {
                    "paymentId": "550e8400-e29b-41d4-a716-446655440002",
                    "amount": 1200,
                    "currency": "INR",
                    "status": "COMPENSATED",
                    "eventType": "payment.compensated"
                }
                """;

        assertDoesNotThrow(() -> listener.onPaymentEvent(json, "payment.events", 0, 12L, null));

        assertEquals(1.0, meterRegistry.get("payflow.notifications.received.total")
                .tag("event_type", "payment.compensated")
                .counter().count());
        assertEquals(1.0, meterRegistry.get("payflow.notifications.sent.total")
                .tag("event_type", "payment.compensated")
                .tag("status", "REFUNDED")
                .counter().count());
    }

    @Test
    @DisplayName("Unwraps a ConsumerRecord that Spring Kafka passes for an Object payload parameter")
    void testConsumerRecordPayloadIsUnwrapped() {
        String json = """
                {"paymentId": "550e8400-e29b-41d4-a716-446655440009", "amount": 1200,
                 "currency": "INR", "status": "CREATED"}
                """;
        ConsumerRecord<String, String> record = new ConsumerRecord<>("payment.events", 2, 0L, "key", json);

        assertDoesNotThrow(() -> listener.onPaymentEvent(record, "payment.events", 2, 0L, "key"));

        assertEquals(1.0, meterRegistry.get("payflow.notifications.received.total")
                .tag("event_type", "payment.created")
                .counter().count());
    }

    @Test
    @DisplayName("Consume payment.saga.start event successfully")
    void testOnPaymentSagaStart() {
        String json = """
                {
                    "paymentId": "550e8400-e29b-41d4-a716-446655440003",
                    "sourceAccountId": "acc-1",
                    "destAccountId": "acc-2",
                    "amount": 750,
                    "currency": "INR",
                    "eventType": "payment.saga.start"
                }
                """;

        assertDoesNotThrow(() -> listener.onPaymentEvent(json, "payment.events", 0, 13L, null));

        assertEquals(1.0, meterRegistry.get("payflow.notifications.received.total")
                .tag("event_type", "payment.saga.start")
                .counter().count());
        assertEquals(1.0, meterRegistry.get("payflow.notifications.sent.total")
                .tag("event_type", "payment.saga.start")
                .tag("status", "INITIATED")
                .counter().count());
    }

    @Test
    @DisplayName("Consume enveloped outbox message payload as byte array")
    void testEnvelopedOutboxPayloadBytes() {
        String json = """
                {
                    "aggregateId": "550e8400-e29b-41d4-a716-446655440004",
                    "payload": {
                        "paymentId": "550e8400-e29b-41d4-a716-446655440004",
                        "status": "COMPLETED",
                        "amount": "3000",
                        "currency": "INR"
                    }
                }
                """;

        byte[] payloadBytes = json.getBytes(StandardCharsets.UTF_8);
        assertDoesNotThrow(() -> listener.onPaymentEvent(payloadBytes, "payment.events", 1, 45L, "key-outbox"));

        assertEquals(1.0, meterRegistry.get("payflow.notifications.received.total")
                .tag("event_type", "payment.completed")
                .counter().count());
    }

    @Test
    @DisplayName("Malformed JSON payload does not crash listener and records error metric")
    void testMalformedPayload_RecordsError() {
        String malformedJson = "{ invalid json content: }";

        assertDoesNotThrow(() -> listener.onPaymentEvent(malformedJson, "payment.events", 0, 99L, null));

        assertEquals(1.0, meterRegistry.get("payflow.notifications.error.total")
                .tag("error_type", "parse_error")
                .counter().count());
    }
}
