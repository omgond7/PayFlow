package com.payflow.common.kafka;

import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.KafkaProducerService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Service managing Dead Letter Queue inspections and message reprocessing replay.
 */
@Service
@ConditionalOnClass(JdbcTemplate.class)
// Property-based rather than @ConditionalOnBean(JdbcTemplate): this class is also component-scanned,
// where bean conditions run before auto-configured JdbcTemplate exists and silently drop the bean.
@ConditionalOnProperty(prefix = "spring.datasource", name = "url")
@SuppressWarnings("null")
public class DlqService {

    private static final Logger log = LoggerFactory.getLogger(DlqService.class);

    private static final String SELECT_UNPROCESSED_SQL =
            "SELECT id, topic, msg_key, payload::text, error_msg, created_at, reprocessed_at " +
            "FROM dead_letter_queue WHERE reprocessed_at IS NULL ORDER BY id ASC LIMIT ?";

    private static final String SELECT_ALL_SQL =
            "SELECT id, topic, msg_key, payload::text, error_msg, created_at, reprocessed_at " +
            "FROM dead_letter_queue ORDER BY id DESC LIMIT ?";

    private static final String SELECT_BY_ID_SQL =
            "SELECT id, topic, msg_key, payload::text, error_msg, created_at, reprocessed_at " +
            "FROM dead_letter_queue WHERE id = ?";

    private static final String SELECT_FOR_UPDATE_SQL =
            "SELECT id, topic, msg_key, payload::text, error_msg, created_at, reprocessed_at " +
            "FROM dead_letter_queue WHERE id = ? FOR UPDATE";

    private static final String UPDATE_REPROCESSED_SQL =
            "UPDATE dead_letter_queue SET reprocessed_at = NOW() WHERE id = ? AND reprocessed_at IS NULL";

    private static final String UPDATE_REPROCESSED_WITH_ACTOR_SQL =
            "UPDATE dead_letter_queue SET reprocessed_at = NOW(), reprocessed_by = ? WHERE id = ? AND reprocessed_at IS NULL";

    private static final String COUNT_UNPROCESSED_SQL =
            "SELECT COUNT(*) FROM dead_letter_queue WHERE reprocessed_at IS NULL";

    private final JdbcTemplate jdbcTemplate;
    private final KafkaProducerService kafkaProducerService;
    private final MeterRegistry meterRegistry;

    private final RowMapper<DlqMessage> rowMapper = (rs, rowNum) -> {
        Timestamp createdTs = rs.getTimestamp("created_at");
        Timestamp reprocessedTs = rs.getTimestamp("reprocessed_at");
        return new DlqMessage(
                rs.getLong("id"),
                rs.getString("topic"),
                rs.getString("msg_key"),
                rs.getString("payload"),
                rs.getString("error_msg"),
                createdTs != null ? createdTs.toInstant() : Instant.now(),
                reprocessedTs != null ? reprocessedTs.toInstant() : null
        );
    };

    @Autowired
    public DlqService(
            JdbcTemplate jdbcTemplate,
            @Autowired(required = false) KafkaProducerService kafkaProducerService,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
        this.kafkaProducerService = kafkaProducerService;
        this.meterRegistry = meterRegistry;
    }

    public DlqService(JdbcTemplate jdbcTemplate, KafkaProducerService kafkaProducerService) {
        this(jdbcTemplate, kafkaProducerService, null);
    }

    /**
     * Lists unprocessed dead letter queue messages up to the requested limit.
     */
    public List<DlqMessage> listUnprocessed(int limit) {
        int maxLimit = Math.max(1, Math.min(limit, 1000));
        return jdbcTemplate.query(SELECT_UNPROCESSED_SQL, rowMapper, maxLimit);
    }

    /**
     * Lists all dead letter queue messages up to the requested limit.
     */
    public List<DlqMessage> listAll(int limit) {
        int maxLimit = Math.max(1, Math.min(limit, 1000));
        return jdbcTemplate.query(SELECT_ALL_SQL, rowMapper, maxLimit);
    }

    /**
     * Finds a single DLQ message by primary ID.
     */
    public Optional<DlqMessage> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        try {
            DlqMessage msg = jdbcTemplate.queryForObject(SELECT_BY_ID_SQL, rowMapper, id);
            return Optional.ofNullable(msg);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    /**
     * Reprocesses a poison-pill message by re-publishing it to its origin topic and marking it reprocessed.
     *
     * @param id primary ID of the DLQ row
     * @return true if successfully reprocessed
     */
    @Transactional
    public boolean reprocessMessage(Long id) {
        return reprocessMessage(id, null);
    }

    /**
     * Reprocesses a poison-pill message by re-publishing it to its origin topic, marking it reprocessed,
     * and recording an audit trail of the authorized operator.
     *
     * @param id            primary ID of the DLQ row
     * @param reprocessedBy authenticated principal or operator identifier triggering the replay
     * @return true if successfully reprocessed
     */
    @Transactional
    public boolean reprocessMessage(Long id, String reprocessedBy) {
        if (id == null) {
            throw PayFlowException.validation("DLQ message ID must not be null");
        }

        DlqMessage msg;
        try {
            msg = jdbcTemplate.queryForObject(SELECT_FOR_UPDATE_SQL, rowMapper, id);
        } catch (EmptyResultDataAccessException e) {
            throw PayFlowException.notFoundf("Dead letter queue entry %d not found", id);
        }

        if (msg.isReprocessed()) {
            throw PayFlowException.conflict(
                    String.format("Dead letter queue entry %d has already been reprocessed at %s", id, msg.reprocessedAt())
            );
        }

        if (kafkaProducerService == null) {
            incrementMetric("error");
            throw PayFlowException.internal("KafkaProducerService is not configured for DLQ replay", null);
        }

        String actor = reprocessedBy != null && !reprocessedBy.isBlank() ? reprocessedBy : "system";
        log.info("DLQ replay initiated: id={}, topic={}, key={}, actor={}", id, msg.topic(), msg.msgKey(), actor);

        try {
            byte[] payloadBytes = msg.payload() != null ? msg.payload().getBytes(StandardCharsets.UTF_8) : new byte[0];
            kafkaProducerService.publish(msg.topic(), msg.msgKey(), payloadBytes);

            int rowsUpdated;
            if (reprocessedBy != null && !reprocessedBy.isBlank()) {
                try {
                    rowsUpdated = jdbcTemplate.update(UPDATE_REPROCESSED_WITH_ACTOR_SQL, actor, id);
                } catch (Exception ex) {
                    log.debug("Falling back to standard reprocessed marker without actor column: {}", ex.getMessage());
                    rowsUpdated = jdbcTemplate.update(UPDATE_REPROCESSED_SQL, id);
                }
            } else {
                rowsUpdated = jdbcTemplate.update(UPDATE_REPROCESSED_SQL, id);
            }

            if (rowsUpdated == 0) {
                log.warn("DLQ message {} reprocess marker was not updated (possibly raced)", id);
            }

            log.info("Successfully reprocessed DLQ entry: id={}, topic={}, key={}, actor={}", id, msg.topic(), msg.msgKey(), actor);
            incrementMetric("success");
            return true;
        } catch (Exception ex) {
            log.error("Failed to reprocess DLQ entry {} by actor {}: {}", id, actor, ex.getMessage(), ex);
            incrementMetric("error");
            if (ex instanceof PayFlowException pfe) {
                throw pfe;
            }
            throw PayFlowException.internal("Failed to reprocess DLQ entry " + id + ": " + ex.getMessage(), ex);
        }
    }

    /**
     * Counts the total number of currently unprocessed dead letter queue entries.
     */
    public long countUnprocessed() {
        try {
            Long count = jdbcTemplate.queryForObject(COUNT_UNPROCESSED_SQL, Long.class);
            return count != null ? count : 0L;
        } catch (Exception e) {
            log.warn("Failed to count unprocessed DLQ messages: {}", e.getMessage());
            return 0L;
        }
    }

    private void incrementMetric(String status) {
        if (meterRegistry != null) {
            try {
                Counter.builder("payflow.dlq.reprocessed.total")
                        .tag("status", status)
                        .register(meterRegistry)
                        .increment();
            } catch (Exception ignored) {
            }
        }
    }
}
