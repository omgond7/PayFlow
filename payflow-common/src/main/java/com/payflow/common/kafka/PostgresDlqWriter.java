package com.payflow.common.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
// Property-based rather than @ConditionalOnBean(JdbcTemplate): this class is also component-scanned,
// where bean conditions run before auto-configured JdbcTemplate exists and silently drop the bean.
@ConditionalOnProperty(prefix = "spring.datasource", name = "url")
@SuppressWarnings("null")
public class PostgresDlqWriter {

    private static final Logger log = LoggerFactory.getLogger(PostgresDlqWriter.class);
    private static final int MAX_ERROR_MSG_LENGTH = 4000;

    private static final String INSERT_DLQ_SQL =
            "INSERT INTO dead_letter_queue (topic, msg_key, payload, error_msg) VALUES (?, ?, ?::jsonb, ?)";

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Autowired
    public PostgresDlqWriter(
            JdbcTemplate jdbcTemplate,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper != null ? objectMapper : JsonMapper.builder().findAndAddModules().build();
    }

    public PostgresDlqWriter(JdbcTemplate jdbcTemplate) {
        this(jdbcTemplate, null);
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
        String payloadJson;
        if (value != null && value.length > 0) {
            String raw = new String(value, StandardCharsets.UTF_8).trim();
            try {
                // Validate if it is valid JSON
                JsonNode tree = objectMapper.readTree(raw);
                payloadJson = objectMapper.writeValueAsString(tree);
            } catch (Exception e) {
                // If not valid JSON, safely serialize raw text as a valid JSON string literal
                try {
                    payloadJson = objectMapper.writeValueAsString(raw);
                } catch (Exception ex) {
                    payloadJson = "{}";
                }
            }
        } else {
            payloadJson = "{}";
        }

        String errorMsg = extractErrorMessage(error);

        try {
            jdbcTemplate.update(INSERT_DLQ_SQL, topic, key, payloadJson, errorMsg);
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
        String full = sw.toString();
        if (full.length() > MAX_ERROR_MSG_LENGTH) {
            return full.substring(0, MAX_ERROR_MSG_LENGTH) + "... [truncated]";
        }
        return full;
    }
}

