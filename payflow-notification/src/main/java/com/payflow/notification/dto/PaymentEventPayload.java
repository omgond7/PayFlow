package com.payflow.notification.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * DTO capturing payment events consumed from the Kafka 'payment.events' topic.
 * Supports both direct domain event payloads and enveloped Outbox event structures.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentEventPayload(
        @JsonProperty("paymentId") String paymentId,
        @JsonProperty("idempotencyKey") String idempotencyKey,
        @JsonProperty("sourceAccountId") String sourceAccountId,
        @JsonProperty("destAccountId") String destAccountId,
        @JsonProperty("amount") Long amount,
        @JsonProperty("currency") String currency,
        @JsonProperty("status") String status,
        @JsonProperty("eventType") String eventType,
        @JsonProperty("errorMessage") String errorMessage,
        @JsonProperty("createdAt") String createdAt,
        @JsonProperty("aggregateId") String aggregateId,
        @JsonProperty("payload") Map<String, Object> payload
) {
    /**
     * Resolves the effective payment ID from either direct field or envelope aggregateId.
     */
    public String getEffectivePaymentId() {
        if (paymentId != null && !paymentId.isBlank()) {
            return paymentId;
        }
        if (aggregateId != null && !aggregateId.isBlank()) {
            return aggregateId;
        }
        if (payload != null && payload.get("paymentId") != null) {
            return payload.get("paymentId").toString();
        }
        return "UNKNOWN";
    }

    /**
     * Resolves the effective event type or status.
     */
    public String getEffectiveEventType() {
        if (eventType != null && !eventType.isBlank()) {
            return eventType.toLowerCase();
        }
        if (status != null && !status.isBlank()) {
            return "payment." + status.toLowerCase();
        }
        if (payload != null) {
            if (payload.get("eventType") != null) {
                return payload.get("eventType").toString().toLowerCase();
            }
            if (payload.get("status") != null) {
                return "payment." + payload.get("status").toString().toLowerCase();
            }
        }
        return "payment.unknown";
    }

    /**
     * Resolves the effective payment amount.
     */
    public Long getEffectiveAmount() {
        if (amount != null) {
            return amount;
        }
        if (payload != null && payload.get("amount") != null) {
            try {
                return Long.parseLong(payload.get("amount").toString());
            } catch (NumberFormatException ignored) {}
        }
        return 0L;
    }

    /**
     * Resolves the currency.
     */
    public String getEffectiveCurrency() {
        if (currency != null && !currency.isBlank()) {
            return currency;
        }
        if (payload != null && payload.get("currency") != null) {
            return payload.get("currency").toString();
        }
        return "INR";
    }

    /**
     * Resolves the error message if any.
     */
    public String getEffectiveErrorMessage() {
        if (errorMessage != null && !errorMessage.isBlank()) {
            return errorMessage;
        }
        if (payload != null && payload.get("errorMessage") != null) {
            return payload.get("errorMessage").toString();
        }
        return "None";
    }
}
