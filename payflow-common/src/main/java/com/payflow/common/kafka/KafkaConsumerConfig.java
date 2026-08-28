package com.payflow.common.kafka;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Configures Kafka consumer listener container factory with Dead Letter Queue (DLQ) error recovery.
 */
@Configuration
@ConditionalOnClass(ConcurrentKafkaListenerContainerFactory.class)
@SuppressWarnings("null")
public class KafkaConsumerConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerConfig.class);

    @Bean
    @ConditionalOnMissingBean(name = "kafkaDlqErrorHandler")
    public CommonErrorHandler kafkaDlqErrorHandler(ObjectProvider<PostgresDlqWriter> dlqWriterProvider) {
        ConsumerRecordRecoverer recoverer = (ConsumerRecord<?, ?> record, Exception exception) -> {
            log.error("Kafka consumer exhausted retries on topic={}, partition={}, offset={}, key={}. Routing to DLQ.",
                    record.topic(), record.partition(), record.offset(), record.key(), exception);
            
            PostgresDlqWriter dlqWriter = dlqWriterProvider.getIfAvailable();
            if (dlqWriter != null) {
                byte[] payloadBytes;
                if (record.value() instanceof byte[] bytes) {
                    payloadBytes = bytes;
                } else if (record.value() != null) {
                    payloadBytes = record.value().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                } else {
                    payloadBytes = new byte[0];
                }
                String keyStr = record.key() != null ? record.key().toString() : null;
                dlqWriter.writeDead(record.topic(), keyStr, payloadBytes, exception);
            } else {
                log.warn("PostgresDlqWriter bean is not available to persist dead letter message for topic={}", record.topic());
            }
        };

        // 3 retry attempts with 100ms interval before invoking recoverer
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, new FixedBackOff(100L, 3L));
        return errorHandler;
    }

    @Bean
    @ConditionalOnMissingBean(name = "kafkaListenerContainerFactory")
    @ConditionalOnBean(ConsumerFactory.class)
    public ConcurrentKafkaListenerContainerFactory<String, byte[]> kafkaListenerContainerFactory(
            ConsumerFactory<String, byte[]> consumerFactory,
            CommonErrorHandler commonErrorHandler) {
        ConcurrentKafkaListenerContainerFactory<String, byte[]> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setCommonErrorHandler(commonErrorHandler);
        return factory;
    }
}
