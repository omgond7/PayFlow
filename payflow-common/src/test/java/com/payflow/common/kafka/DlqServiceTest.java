package com.payflow.common.kafka;

import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.KafkaProducerService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test suite for DlqService and DlqMetrics.
 */
@ExtendWith(MockitoExtension.class)
@SuppressWarnings("unchecked")
public class DlqServiceTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private KafkaProducerService kafkaProducerService;

    private MeterRegistry meterRegistry;
    private DlqService dlqService;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        dlqService = new DlqService(jdbcTemplate, kafkaProducerService, meterRegistry);
    }

    @Test
    @DisplayName("listUnprocessed returns pending messages from JdbcTemplate")
    void testListUnprocessed() {
        DlqMessage msg1 = new DlqMessage(1L, "payment.events", "pay-1", "{\"amount\":100}", "Network error", Instant.now(), null);
        DlqMessage msg2 = new DlqMessage(2L, "account.events", "acc-1", "{\"holdId\":9}", "Timeout", Instant.now(), null);

        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(50)))
                .thenReturn(List.of(msg1, msg2));

        List<DlqMessage> result = dlqService.listUnprocessed(50);

        assertEquals(2, result.size());
        assertEquals(1L, result.get(0).id());
        assertFalse(result.get(0).isReprocessed());
    }

    @Test
    @DisplayName("findById returns Optional containing message when found")
    void testFindById_Found() {
        DlqMessage msg = new DlqMessage(10L, "payment.events", "pay-10", "{}", "Err", Instant.now(), null);
        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), eq(10L)))
                .thenReturn(msg);

        Optional<DlqMessage> opt = dlqService.findById(10L);

        assertTrue(opt.isPresent());
        assertEquals(10L, opt.get().id());
    }

    @Test
    @DisplayName("findById returns empty Optional when not found")
    void testFindById_NotFound() {
        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), eq(99L)))
                .thenThrow(new EmptyResultDataAccessException(1));

        Optional<DlqMessage> opt = dlqService.findById(99L);

        assertTrue(opt.isEmpty());
    }

    @Test
    @DisplayName("reprocessMessage successfully replays message to Kafka and updates DB")
    void testReprocessMessage_Success() {
        DlqMessage msg = new DlqMessage(
                5L,
                "payment.events",
                "pay-55",
                "{\"paymentId\":\"uuid-55\",\"status\":\"CREATED\"}",
                "Simulated DB timeout",
                Instant.now(),
                null
        );

        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), eq(5L)))
                .thenReturn(msg);
        when(jdbcTemplate.update(anyString(), eq(5L)))
                .thenReturn(1);

        boolean reprocessed = dlqService.reprocessMessage(5L);

        assertTrue(reprocessed);

        // Verify Kafka replay
        ArgumentCaptor<byte[]> payloadCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(kafkaProducerService).publish(eq("payment.events"), eq("pay-55"), payloadCaptor.capture());
        assertArrayEquals("{\"paymentId\":\"uuid-55\",\"status\":\"CREATED\"}".getBytes(StandardCharsets.UTF_8), payloadCaptor.getValue());

        // Verify DB update
        verify(jdbcTemplate).update(eq("UPDATE dead_letter_queue SET reprocessed_at = NOW() WHERE id = ? AND reprocessed_at IS NULL"), eq(5L));

        // Verify metric increment
        Counter counter = meterRegistry.find("payflow.dlq.reprocessed.total")
                .tag("status", "success")
                .counter();
        assertNotNull(counter);
        assertEquals(1.0, counter.count());
    }

    @Test
    @DisplayName("reprocessMessage with explicit actor updates DB with reprocessed_by and records audit")
    void testReprocessMessage_WithAuditedActor_Success() {
        DlqMessage msg = new DlqMessage(
                6L,
                "payment.events",
                "pay-66",
                "{\"paymentId\":\"uuid-66\"}",
                "Simulated error",
                Instant.now(),
                null
        );

        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), eq(6L)))
                .thenReturn(msg);
        when(jdbcTemplate.update(anyString(), eq("admin_alice"), eq(6L)))
                .thenReturn(1);

        boolean reprocessed = dlqService.reprocessMessage(6L, "admin_alice");

        assertTrue(reprocessed);
        verify(kafkaProducerService).publish(eq("payment.events"), eq("pay-66"), any(byte[].class));
        verify(jdbcTemplate).update(
                eq("UPDATE dead_letter_queue SET reprocessed_at = NOW(), reprocessed_by = ? WHERE id = ? AND reprocessed_at IS NULL"),
                eq("admin_alice"),
                eq(6L)
        );
    }

    @Test
    @DisplayName("reprocessMessage throws 404 NOT_FOUND when record is missing")
    void testReprocessMessage_NotFound() {
        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), eq(100L)))
                .thenThrow(new EmptyResultDataAccessException(1));

        PayFlowException ex = assertThrows(PayFlowException.class, () -> dlqService.reprocessMessage(100L));

        assertEquals(ErrorCode.NOT_FOUND, ex.getCode());
        verify(kafkaProducerService, never()).publish(any(), any(), any());
    }

    @Test
    @DisplayName("reprocessMessage throws 409 CONFLICT when record is already reprocessed")
    void testReprocessMessage_AlreadyReprocessed() {
        DlqMessage alreadyReprocessed = new DlqMessage(
                7L,
                "payment.events",
                "pay-7",
                "{}",
                "Err",
                Instant.now().minusSeconds(300),
                Instant.now().minusSeconds(100)
        );

        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), eq(7L)))
                .thenReturn(alreadyReprocessed);

        PayFlowException ex = assertThrows(PayFlowException.class, () -> dlqService.reprocessMessage(7L));

        assertEquals(ErrorCode.CONFLICT, ex.getCode());
        verify(kafkaProducerService, never()).publish(any(), any(), any());
    }

    @Test
    @DisplayName("reprocessMessage records error metric and throws when Kafka publish fails")
    void testReprocessMessage_KafkaFailure() {
        DlqMessage msg = new DlqMessage(8L, "payment.events", "pay-8", "{}", "Err", Instant.now(), null);
        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), eq(8L)))
                .thenReturn(msg);
        doThrow(new RuntimeException("Kafka broker down"))
                .when(kafkaProducerService).publish(anyString(), anyString(), any());

        PayFlowException ex = assertThrows(PayFlowException.class, () -> dlqService.reprocessMessage(8L));

        assertEquals(ErrorCode.INTERNAL_ERROR, ex.getCode());

        Counter errorCounter = meterRegistry.find("payflow.dlq.reprocessed.total")
                .tag("status", "error")
                .counter();
        assertNotNull(errorCounter);
        assertEquals(1.0, errorCounter.count());
    }

    @Test
    @DisplayName("countUnprocessed returns number of pending messages")
    void testCountUnprocessed() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class)))
                .thenReturn(42L);

        long count = dlqService.countUnprocessed();

        assertEquals(42L, count);
    }

    @Test
    @DisplayName("DlqMetrics registers Prometheus gauge reflecting countUnprocessed")
    void testDlqMetrics_GaugeBinding() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class)))
                .thenReturn(15L);

        DlqMetrics dlqMetrics = new DlqMetrics(dlqService);
        dlqMetrics.bindTo(meterRegistry);

        Gauge gauge = meterRegistry.find(DlqMetrics.METRIC_DLQ_UNPROCESSED_COUNT).gauge();
        assertNotNull(gauge);
        assertEquals(15.0, gauge.value());
    }
}
