package com.payflow.common.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

/**
 * Persists failed / poison-pill Kafka messages into the PostgreSQL {@code dead_letter_queue} table.
 */
@Component
@ConditionalOnClass(JdbcTemplate.class)
@ConditionalOnBean(JdbcTemplate.class)
@SuppressWarnings("null")
public class PostgresDlqWriter {

    private static final Logger log = LoggerFactory.getLogger(PostgresDlqWriter.class);

    private static final String INSERT_DLQ_SQL =
            "INSERT INTO dead_letter_queue (topic, msg_key, payload, error_msg) VALUES (?, ?, ?::jsonb, ?)";

    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public PostgresDlqWriter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Writes a poisoned or failed message to the dead letter queue table.
     *
     * @param topic destination or origin topic name
     * @param key   message routing key
     * @param value message payload bytes
     * @param error root cause exception
     */
    public void writeDead(String topic, String key, byte[] value, Exception error) {
        String payloadStr;
        if (value != null && value.length > 0) {
            String raw = new String(value, StandardCharsets.UTF_8).trim();
            // Ensure payload is valid JSON format for jsonb column
            if ((raw.startsWith("{") && raw.endsWith("}")) || (raw.startsWith("[") && raw.endsWith("]"))) {
                payloadStr = raw;
            } else {
                // Escape raw string as a JSON string literal
                payloadStr = "\"" + raw.replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "") + "\"";
            }
        } else {
            payloadStr = "{}";
        }

        String errorMsg = extractErrorMessage(error);

        try {
            jdbcTemplate.update(INSERT_DLQ_SQL, topic, key, payloadStr, errorMsg);
            log.warn("Written poisoned message to dead_letter_queue: topic={}, key={}, error={}", topic, key, errorMsg);
        } catch (Exception ex) {
            log.error("Failed to write dead letter queue entry for topic={}, key={}: {}", topic, key, ex.getMessage(), ex);
        }
    }

    private String extractErrorMessage(Exception error) {
        if (error == null) {
            return "Unknown error";
        }
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        error.printStackTrace(pw);
        return sw.toString();
    }
}
