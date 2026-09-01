package com.payflow.common.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

import java.util.Map;

/**
 * Task 56: Programmatic Kafka Topic and Partition Provisioning for PayFlow.
 *
 * Configures the 4 core domain topics with 6 partitions each for scalable parallel processing:
 * 1. payment.events: Payment lifecycle state transitions and saga domain events.
 * 2. account.events: Account creation, hold reservations, and balance adjustments.
 * 3. ledger.events: Immutable double-entry bookkeeping journal records.
 * 4. notification.events: Asynchronous notification dispatches and customer webhook events.
 */
@Configuration
@ConditionalOnClass(KafkaAdmin.class)
public class KafkaTopicConfig {

    public static final String TOPIC_PAYMENT_EVENTS = "payment.events";
    public static final String TOPIC_ACCOUNT_EVENTS = "account.events";
    public static final String TOPIC_LEDGER_EVENTS = "ledger.events";
    public static final String TOPIC_NOTIFICATION_EVENTS = "notification.events";

    public static final int DEFAULT_PARTITIONS = 6;
    public static final short DEFAULT_REPLICATION_FACTOR = 1;

    @Value("${payflow.kafka.partitions:6}")
    private int partitions;

    @Value("${payflow.kafka.replication-factor:1}")
    private short replicationFactor;

    @Value("${payflow.kafka.retention-ms:604800000}") // 7 days default retention
    private String retentionMs;

    @Bean
    public NewTopic paymentEventsTopic() {
        return TopicBuilder.name(TOPIC_PAYMENT_EVENTS)
                .partitions(partitions > 0 ? partitions : DEFAULT_PARTITIONS)
                .replicas(replicationFactor > 0 ? replicationFactor : DEFAULT_REPLICATION_FACTOR)
                .configs(Map.of(
                        "retention.ms", retentionMs,
                        "min.insync.replicas", "1",
                        "cleanup.policy", "delete"
                ))
                .build();
    }

    @Bean
    public NewTopic accountEventsTopic() {
        return TopicBuilder.name(TOPIC_ACCOUNT_EVENTS)
                .partitions(partitions > 0 ? partitions : DEFAULT_PARTITIONS)
                .replicas(replicationFactor > 0 ? replicationFactor : DEFAULT_REPLICATION_FACTOR)
                .configs(Map.of(
                        "retention.ms", retentionMs,
                        "min.insync.replicas", "1",
                        "cleanup.policy", "delete"
                ))
                .build();
    }

    @Bean
    public NewTopic ledgerEventsTopic() {
        return TopicBuilder.name(TOPIC_LEDGER_EVENTS)
                .partitions(partitions > 0 ? partitions : DEFAULT_PARTITIONS)
                .replicas(replicationFactor > 0 ? replicationFactor : DEFAULT_REPLICATION_FACTOR)
                .configs(Map.of(
                        "retention.ms", retentionMs,
                        "min.insync.replicas", "1",
                        "cleanup.policy", "delete"
                ))
                .build();
    }

    @Bean
    public NewTopic notificationEventsTopic() {
        return TopicBuilder.name(TOPIC_NOTIFICATION_EVENTS)
                .partitions(partitions > 0 ? partitions : DEFAULT_PARTITIONS)
                .replicas(replicationFactor > 0 ? replicationFactor : DEFAULT_REPLICATION_FACTOR)
                .configs(Map.of(
                        "retention.ms", retentionMs,
                        "min.insync.replicas", "1",
                        "cleanup.policy", "delete"
                ))
                .build();
    }
}
