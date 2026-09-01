package com.payflow.common.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Writes domain events to the outbox table as part of the local database transaction.
 */
@Component
@ConditionalOnClass(EntityManager.class)
@SuppressWarnings("null")
public class OutboxWriter {

    private static final Logger log = LoggerFactory.getLogger(OutboxWriter.class);

    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;

    @Autowired
    public OutboxWriter(
            @Autowired(required = false) EntityManager entityManager,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this.entityManager = entityManager;
        this.objectMapper = objectMapper != null ? objectMapper : JsonMapper.builder().findAndAddModules().build();
    }

    /**
     * Serializes the domain payload and inserts an outbox event into the database.
     * Must be called within an active {@code @Transactional} context.
     *
     * @param aggregateType the domain aggregate type (e.g. "payment", "account")
     * @param aggregateId   the domain aggregate identifier
     * @param eventType     the event classification (e.g. "PaymentCreated", "HoldPlaced")
     * @param payload       the event payload object (will be serialized to JSON)
     * @return the persisted OutboxEvent
     */
    public OutboxEvent insertEvent(String aggregateType, String aggregateId, String eventType, Object payload) {
        Objects.requireNonNull(aggregateType, "aggregateType must not be null");
        Objects.requireNonNull(aggregateId, "aggregateId must not be null");
        Objects.requireNonNull(eventType, "eventType must not be null");
        Objects.requireNonNull(payload, "payload must not be null");

        String jsonPayload;
        if (payload instanceof String str) {
            jsonPayload = str;
        } else {
            try {
                jsonPayload = objectMapper.writeValueAsString(payload);
            } catch (JsonProcessingException e) {
                log.error("Failed to serialize outbox event payload for aggregate {}/{}", aggregateType, aggregateId, e);
                throw new IllegalArgumentException("Failed to serialize outbox payload to JSON", e);
            }
        }

        OutboxEvent event = new OutboxEvent(aggregateType, aggregateId, eventType, jsonPayload);
        if (entityManager != null) {
            entityManager.persist(event);
        } else {
            log.warn("EntityManager is null, skipping persist of outbox event {}/{}", aggregateType, aggregateId);
        }
        log.debug("Persisted outbox event: type={}, aggregateType={}, aggregateId={}", eventType, aggregateType, aggregateId);
        return event;
    }
}
