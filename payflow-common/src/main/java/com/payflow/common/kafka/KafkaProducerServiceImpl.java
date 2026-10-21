package com.payflow.common.kafka;

import com.payflow.common.outbox.KafkaProducerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Spring Kafka implementation of {@link KafkaProducerService} providing synchronous, acknowledged sends for outbox reliability.
 */
@Component
// The template is resolved lazily instead of guarded by @ConditionalOnBean(KafkaTemplate): when
// component-scanned, that condition runs before Kafka auto-configuration registers the template,
// which silently dropped this bean and left every outbox row unpublished.
@ConditionalOnClass(KafkaTemplate.class)
@SuppressWarnings("null")
public class KafkaProducerServiceImpl implements KafkaProducerService {

    private static final Logger log = LoggerFactory.getLogger(KafkaProducerServiceImpl.class);
    private static final long DEFAULT_SEND_TIMEOUT_SECONDS = 5;
    private final ObjectProvider<KafkaTemplate<String, byte[]>> kafkaTemplateProvider;
    private final KafkaTemplate<String, byte[]> kafkaTemplate;
    private final long sendTimeoutSeconds;

    @Autowired
    public KafkaProducerServiceImpl(
            ObjectProvider<KafkaTemplate<String, byte[]>> kafkaTemplateProvider,
            @org.springframework.beans.factory.annotation.Value("${payflow.kafka.send-timeout-seconds:5}") long sendTimeoutSeconds) {
        this.kafkaTemplateProvider = kafkaTemplateProvider;
        this.kafkaTemplate = null;
        this.sendTimeoutSeconds = sendTimeoutSeconds;
    }

    public KafkaProducerServiceImpl(KafkaTemplate<String, byte[]> kafkaTemplate, long sendTimeoutSeconds) {
        this.kafkaTemplateProvider = null;
        this.kafkaTemplate = kafkaTemplate;
        this.sendTimeoutSeconds = sendTimeoutSeconds;
    }

    public KafkaProducerServiceImpl(KafkaTemplate<String, byte[]> kafkaTemplate) {
        this(kafkaTemplate, DEFAULT_SEND_TIMEOUT_SECONDS);
    }

    private KafkaTemplate<String, byte[]> template() {
        KafkaTemplate<String, byte[]> template = kafkaTemplate != null ? kafkaTemplate
                : (kafkaTemplateProvider != null ? kafkaTemplateProvider.getIfAvailable() : null);
        if (template == null) {
            throw new IllegalStateException("No KafkaTemplate is configured; cannot publish events");
        }
        return template;
    }

    @Override
    public void publish(String topic, String key, byte[] value) {
        try {
            CompletableFuture<SendResult<String, byte[]>> future = template().send(topic, key, value);
            SendResult<String, byte[]> result = future.get(sendTimeoutSeconds, TimeUnit.SECONDS);
            log.debug("Published Kafka event to topic={}, key={}, partition={}, offset={}",
                    topic, key, result.getRecordMetadata().partition(), result.getRecordMetadata().offset());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Interrupted while publishing to Kafka topic={}, key={}", topic, key, e);
            throw new RuntimeException("Kafka publish interrupted for topic " + topic, e);
        } catch (ExecutionException e) {
            log.error("Execution failed while publishing to Kafka topic={}, key={}: {}", topic, key, e.getCause().getMessage(), e);
            throw new RuntimeException("Kafka publish execution failed for topic " + topic, e.getCause());
        } catch (TimeoutException e) {
            log.error("Timed out waiting for Kafka broker acknowledgment for topic={}, key={}", topic, key, e);
            throw new RuntimeException("Kafka publish timed out for topic " + topic, e);
        }
    }
}
