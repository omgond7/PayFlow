package com.payflow.common.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("null")
public class OutboxTest {

    private EntityManager entityManager;
    private JdbcTemplate jdbcTemplate;
    private KafkaProducerService kafkaProducerService;
    private ObjectMapper objectMapper;

    private OutboxWriter outboxWriter;
    private OutboxPoller outboxPoller;

    @BeforeEach
    void setUp() {
        entityManager = Mockito.mock(EntityManager.class);
        jdbcTemplate = Mockito.mock(JdbcTemplate.class);
        kafkaProducerService = Mockito.mock(KafkaProducerService.class);
        objectMapper = JsonMapper.builder().findAndAddModules().build();

        outboxWriter = new OutboxWriter(entityManager, objectMapper);
        outboxPoller = new OutboxPoller(jdbcTemplate, kafkaProducerService);
    }

    @Test
    void testOutboxWriterInsertsEventWithNullPublishedAt() {
        Map<String, Object> payload = Map.of("paymentId", "pay-100", "amount", 5000L);

        OutboxEvent event = outboxWriter.insertEvent("payment", "pay-100", "PaymentCreated", payload);

        assertNotNull(event);
        assertEquals("payment", event.getAggregateType());
        assertEquals("pay-100", event.getAggregateId());
        assertEquals("PaymentCreated", event.getEventType());
        assertNotNull(event.getPayload());
        assertNull(event.getPublishedAt(), "published_at must be null upon insertion");
        assertEquals(0, event.getRetryCount());
        assertNotNull(event.getCreatedAt());

        verify(entityManager, times(1)).persist(event);
    }

    @Test
    void testOutboxWriterThrowsOnNullArguments() {
        assertThrows(NullPointerException.class, () -> outboxWriter.insertEvent(null, "1", "type", "{}"));
        assertThrows(NullPointerException.class, () -> outboxWriter.insertEvent("agg", null, "type", "{}"));
        assertThrows(NullPointerException.class, () -> outboxWriter.insertEvent("agg", "1", null, "{}"));
        assertThrows(NullPointerException.class, () -> outboxWriter.insertEvent("agg", "1", "type", null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testOutboxPollerFetchesAndPublishesSuccessfully() {
        OutboxPoller.OutboxRecord record1 = new OutboxPoller.OutboxRecord(1L, "payment", "pay-1", "PaymentCreated", "{\"amount\":100}");
        OutboxPoller.OutboxRecord record2 = new OutboxPoller.OutboxRecord(2L, "account", "acc-9", "HoldPlaced", "{\"holdId\":99}");

        when(jdbcTemplate.query(anyString(), any(RowMapper.class))).thenReturn(List.of(record1, record2));

        int processed = outboxPoller.pollAndPublish();
        assertEquals(2, processed);

        // Verify Kafka publish for record 1
        verify(kafkaProducerService).publish(eq("payment.events"), eq("pay-1"), eq("{\"amount\":100}".getBytes(StandardCharsets.UTF_8)));
        verify(jdbcTemplate).update(eq("UPDATE outbox_events SET published_at = NOW() WHERE id = ?"), eq(1L));

        // Verify Kafka publish for record 2
        verify(kafkaProducerService).publish(eq("account.events"), eq("acc-9"), eq("{\"holdId\":99}".getBytes(StandardCharsets.UTF_8)));
        verify(jdbcTemplate).update(eq("UPDATE outbox_events SET published_at = NOW() WHERE id = ?"), eq(2L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testOutboxPollerIncrementsRetryCountOnKafkaPublishFailure() {
        OutboxPoller.OutboxRecord record = new OutboxPoller.OutboxRecord(10L, "payment", "pay-err", "PaymentFailed", "{\"error\":\"fail\"}");

        when(jdbcTemplate.query(anyString(), any(RowMapper.class))).thenReturn(List.of(record));
        doThrow(new RuntimeException("Kafka broker unreachable"))
                .when(kafkaProducerService).publish(anyString(), anyString(), any(byte[].class));

        int processed = outboxPoller.pollAndPublish();
        assertEquals(0, processed, "Failed events should not count as published");

        verify(jdbcTemplate, never()).update(eq("UPDATE outbox_events SET published_at = NOW() WHERE id = ?"), any(Object.class));
        verify(jdbcTemplate).update(eq("UPDATE outbox_events SET retry_count = retry_count + 1 WHERE id = ?"), eq(10L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testOutboxPollerReturnsZeroOnEmptyBatch() {
        when(jdbcTemplate.query(anyString(), any(RowMapper.class))).thenReturn(Collections.emptyList());

        int processed = outboxPoller.pollAndPublish();
        assertEquals(0, processed);
        verify(kafkaProducerService, never()).publish(anyString(), anyString(), any());
    }

    @Test
    void testOutboxEventGettersAndSetters() {
        OutboxEvent event = new OutboxEvent();
        event.setId(999L);
        event.setAggregateType("order");
        event.setAggregateId("ord-123");
        event.setEventType("OrderCreated");
        event.setPayload("{\"id\":123}");
        Instant now = Instant.now();
        event.setCreatedAt(now);
        event.setPublishedAt(now);
        event.setRetryCount(3);

        assertEquals(999L, event.getId());
        assertEquals("order", event.getAggregateType());
        assertEquals("ord-123", event.getAggregateId());
        assertEquals("OrderCreated", event.getEventType());
        assertEquals("{\"id\":123}", event.getPayload());
        assertEquals(now, event.getCreatedAt());
        assertEquals(now, event.getPublishedAt());
        assertEquals(3, event.getRetryCount());
    }
}
