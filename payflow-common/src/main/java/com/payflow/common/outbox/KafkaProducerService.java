package com.payflow.common.outbox;

/**
 * Contract for publishing outbox events to Apache Kafka.
 */
public interface KafkaProducerService {

    /**
     * Publishes a message to the target Kafka topic.
     *
     * @param topic the destination topic name
     * @param key   the message key for partition routing
     * @param value the serialized message payload bytes
     */
    void publish(String topic, String key, byte[] value);
}
