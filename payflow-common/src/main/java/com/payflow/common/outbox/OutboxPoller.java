package com.payflow.common.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Background poller that queries unpublished outbox events and publishes them to Apache Kafka.
 * Uses {@code FOR UPDATE SKIP LOCKED} within an active {@code @Transactional} polling boundary
 * to prevent dual-processing by concurrent poller instances.
 */
@Component
@ConditionalOnClass(JdbcTemplate.class)
// Property-based rather than @ConditionalOnBean: this class is also component-scanned, where bean
// conditions run before the auto-configured JdbcTemplate exists and silently drop the poller.
// Services that only read another service's schema (gateway, reconciler) set
// payflow.outbox.poller.enabled=false so they never publish rows they do not own.
@ConditionalOnExpression("'${spring.datasource.url:}' != '' and ${payflow.outbox.poller.enabled:true}")
@SuppressWarnings("null")
public class OutboxPoller {

    private static final Logger log = LoggerFactory.getLogger(OutboxPoller.class);

    private static final String SELECT_UNPUBLISHED_SQL =
            "SELECT id, aggregate_type, aggregate_id, event_type, payload " +
            "FROM outbox_events " +
            "WHERE published_at IS NULL AND retry_count < ? " +
            "ORDER BY id " +
            "LIMIT ? " +
            "FOR UPDATE SKIP LOCKED";

    private static final String MARK_PUBLISHED_SQL =
            "UPDATE outbox_events SET published_at = NOW() WHERE id = ?";

    private static final String INCREMENT_RETRY_SQL =
            "UPDATE outbox_events SET retry_count = retry_count + 1 WHERE id = ?";

    private final JdbcTemplate jdbcTemplate;
    private final KafkaProducerService kafkaProducerService;
    private final int maxRetries;
    private final int batchSize;

    @Autowired
    public OutboxPoller(
            JdbcTemplate jdbcTemplate,
            KafkaProducerService kafkaProducerService,
            @Value("${payflow.outbox.max-retries:5}") int maxRetries,
            @Value("${payflow.outbox.batch-size:100}") int batchSize) {
        this.jdbcTemplate = jdbcTemplate;
        this.kafkaProducerService = kafkaProducerService;
        this.maxRetries = maxRetries;
        this.batchSize = batchSize;
    }

    public OutboxPoller(JdbcTemplate jdbcTemplate, KafkaProducerService kafkaProducerService) {
        this(jdbcTemplate, kafkaProducerService, 5, 100);
    }

    /**
     * Polls unpublished outbox events and publishes them to Kafka.
     * Executes within a transaction so row-level locks (FOR UPDATE SKIP LOCKED) are held
     * throughout the poll, publish, and mark-published operations.
     *
     * @return the number of events processed in this polling cycle
     */
    @Scheduled(fixedDelayString = "${payflow.outbox.poll-interval-ms:500}")
    @Transactional
    public int pollAndPublish() {
        List<OutboxRecord> records = jdbcTemplate.query(
                SELECT_UNPUBLISHED_SQL,
                (rs, rowNum) -> new OutboxRecord(
                        rs.getLong("id"),
                        rs.getString("aggregate_type"),
                        rs.getString("aggregate_id"),
                        rs.getString("event_type"),
                        rs.getString("payload")
                ),
                maxRetries,
                batchSize
        );

        if (records.isEmpty()) {
            return 0;
        }

        int publishedCount = 0;
        for (OutboxRecord record : records) {
            String topic = record.aggregateType() + ".events";
            byte[] payloadBytes = record.payload() != null ? record.payload().getBytes(StandardCharsets.UTF_8) : new byte[0];

            try {
                kafkaProducerService.publish(topic, record.aggregateId(), payloadBytes);
                jdbcTemplate.update(MARK_PUBLISHED_SQL, record.id());
                publishedCount++;
                log.debug("Successfully published outbox event id={} to topic={}", record.id(), topic);
            } catch (Exception e) {
                log.error("Failed to publish outbox event id={} to topic={}: {}", record.id(), topic, e.getMessage(), e);
                jdbcTemplate.update(INCREMENT_RETRY_SQL, record.id());
            }
        }

        return publishedCount;
    }

    public record OutboxRecord(
            Long id,
            String aggregateType,
            String aggregateId,
            String eventType,
            String payload
    ) {
    }
}

