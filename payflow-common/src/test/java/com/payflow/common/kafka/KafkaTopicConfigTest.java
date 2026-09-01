package com.payflow.common.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 56: Unit test verifying KafkaTopicConfig bean definitions and topic partition configuration.
 */
public class KafkaTopicConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(KafkaTopicConfig.class);

    @Test
    @DisplayName("KafkaTopicConfig defines all 4 topics with 6 partitions each and correct configuration")
    void testKafkaTopicDefinitions() {
        contextRunner.run(context -> {
            assertTrue(context.containsBean("paymentEventsTopic"));
            assertTrue(context.containsBean("accountEventsTopic"));
            assertTrue(context.containsBean("ledgerEventsTopic"));
            assertTrue(context.containsBean("notificationEventsTopic"));

            NewTopic paymentTopic = context.getBean("paymentEventsTopic", NewTopic.class);
            assertEquals("payment.events", paymentTopic.name());
            assertEquals(6, paymentTopic.numPartitions());
            assertEquals(1, paymentTopic.replicationFactor());
            assertNotNull(paymentTopic.configs());
            assertEquals("604800000", paymentTopic.configs().get("retention.ms"));
            assertEquals("delete", paymentTopic.configs().get("cleanup.policy"));

            NewTopic accountTopic = context.getBean("accountEventsTopic", NewTopic.class);
            assertEquals("account.events", accountTopic.name());
            assertEquals(6, accountTopic.numPartitions());
            assertEquals(1, accountTopic.replicationFactor());

            NewTopic ledgerTopic = context.getBean("ledgerEventsTopic", NewTopic.class);
            assertEquals("ledger.events", ledgerTopic.name());
            assertEquals(6, ledgerTopic.numPartitions());
            assertEquals(1, ledgerTopic.replicationFactor());

            NewTopic notificationTopic = context.getBean("notificationEventsTopic", NewTopic.class);
            assertEquals("notification.events", notificationTopic.name());
            assertEquals(6, notificationTopic.numPartitions());
            assertEquals(1, notificationTopic.replicationFactor());
        });
    }

    @Test
    @DisplayName("KafkaTopicConfig respects custom partition and replication properties")
    void testCustomTopicConfiguration() {
        new ApplicationContextRunner()
                .withUserConfiguration(KafkaTopicConfig.class)
                .withPropertyValues(
                        "payflow.kafka.partitions=12",
                        "payflow.kafka.replication-factor=3",
                        "payflow.kafka.retention-ms=86400000"
                )
                .run(context -> {
                    NewTopic paymentTopic = context.getBean("paymentEventsTopic", NewTopic.class);
                    assertEquals("payment.events", paymentTopic.name());
                    assertEquals(12, paymentTopic.numPartitions());
                    assertEquals(3, paymentTopic.replicationFactor());
                    assertEquals("86400000", paymentTopic.configs().get("retention.ms"));
                });
    }
}
