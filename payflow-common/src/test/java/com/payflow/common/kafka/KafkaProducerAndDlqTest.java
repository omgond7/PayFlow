package com.payflow.common.kafka;

import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.support.SendResult;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("null")
public class KafkaProducerAndDlqTest {

    private KafkaTemplate<String, byte[]> kafkaTemplate;
    private JdbcTemplate jdbcTemplate;
    private PostgresDlqWriter postgresDlqWriter;
    private KafkaProducerServiceImpl kafkaProducerService;
    private KafkaConsumerConfig kafkaConsumerConfig;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        kafkaTemplate = mock(KafkaTemplate.class);
        jdbcTemplate = mock(JdbcTemplate.class);
        postgresDlqWriter = new PostgresDlqWriter(jdbcTemplate);
        kafkaProducerService = new KafkaProducerServiceImpl(kafkaTemplate);
        kafkaConsumerConfig = new KafkaConsumerConfig();
    }

    @Test
    void testKafkaProducerPublishesSynchronously() {
        String topic = "payment.events";
        String key = "pay-100";
        byte[] payload = "{\"status\":\"COMPLETED\"}".getBytes(StandardCharsets.UTF_8);

        RecordMetadata recordMetadata = new RecordMetadata(
                new TopicPartition(topic, 0),
                0L,
                0,
                System.currentTimeMillis(),
                0,
                0
        );
        SendResult<String, byte[]> sendResult = new SendResult<>(null, recordMetadata);
        CompletableFuture<SendResult<String, byte[]>> future = CompletableFuture.completedFuture(sendResult);

        when(kafkaTemplate.send(topic, key, payload)).thenReturn(future);

        kafkaProducerService.publish(topic, key, payload);

        verify(kafkaTemplate, times(1)).send(topic, key, payload);
    }

    @Test
    void testKafkaProducerThrowsOnSendFailure() {
        String topic = "payment.events";
        String key = "pay-err";
        byte[] payload = "{}".getBytes(StandardCharsets.UTF_8);

        CompletableFuture<SendResult<String, byte[]>> future = new CompletableFuture<>();
        future.completeExceptionally(new RuntimeException("Broker disconnected"));

        when(kafkaTemplate.send(topic, key, payload)).thenReturn(future);

        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                kafkaProducerService.publish(topic, key, payload));
        assertTrue(ex.getMessage().contains("Kafka publish execution failed"));
    }

    @Test
    void testPostgresDlqWriterInsertsJsonPayload() {
        String topic = "account.events";
        String key = "acc-555";
        byte[] payload = "{\"error\":\"insufficient_funds\"}".getBytes(StandardCharsets.UTF_8);
        Exception error = new IllegalStateException("Balance lock failed");

        postgresDlqWriter.writeDead(topic, key, payload, error);

        ArgumentCaptor<Object> argsCaptor = ArgumentCaptor.forClass(Object.class);
        verify(jdbcTemplate, times(1)).update(
                eq("INSERT INTO dead_letter_queue (topic, msg_key, payload, error_msg) VALUES (?, ?, ?::jsonb, ?)"),
                argsCaptor.capture(),
                argsCaptor.capture(),
                argsCaptor.capture(),
                argsCaptor.capture()
        );

        var captured = argsCaptor.getAllValues();
        assertEquals(topic, captured.get(0));
        assertEquals(key, captured.get(1));
        assertEquals("{\"error\":\"insufficient_funds\"}", captured.get(2));
        assertTrue(captured.get(3).toString().contains("Balance lock failed"));
    }

    @Test
    void testPostgresDlqWriterHandlesPlainStringPayload() {
        String topic = "notification.events";
        String key = "notif-1";
        byte[] payload = "Plain non-json message".getBytes(StandardCharsets.UTF_8);
        Exception error = new RuntimeException("Parse error");

        postgresDlqWriter.writeDead(topic, key, payload, error);

        ArgumentCaptor<Object> argsCaptor = ArgumentCaptor.forClass(Object.class);
        verify(jdbcTemplate, times(1)).update(
                anyString(),
                argsCaptor.capture(),
                argsCaptor.capture(),
                argsCaptor.capture(),
                argsCaptor.capture()
        );

        var captured = argsCaptor.getAllValues();
        assertEquals("\"Plain non-json message\"", captured.get(2));
    }

    @Test
    void testPostgresDlqWriterTruncatesMassiveErrorStackTrace() {
        String topic = "payment.events";
        String key = "pay-large-err";
        byte[] payload = "{}".getBytes(StandardCharsets.UTF_8);

        // Build deeply nested exception to produce > 4000 char stack trace
        Exception root = new RuntimeException("Root reason " + "x".repeat(500));
        for (int i = 0; i < 30; i++) {
            root = new RuntimeException("Nested layer " + i + " " + "y".repeat(200), root);
        }

        postgresDlqWriter.writeDead(topic, key, payload, root);

        ArgumentCaptor<Object> argsCaptor = ArgumentCaptor.forClass(Object.class);
        verify(jdbcTemplate, times(1)).update(
                anyString(),
                argsCaptor.capture(),
                argsCaptor.capture(),
                argsCaptor.capture(),
                argsCaptor.capture()
        );

        var captured = argsCaptor.getAllValues();
        String errorMsg = (String) captured.get(3);
        assertTrue(errorMsg.length() <= 4000 + "... [truncated]".length(), "Error message must be bounded to 4000 chars + suffix");
        assertTrue(errorMsg.endsWith("... [truncated]"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testKafkaConsumerConfigCreatesErrorHandlerAndFactory() {
        ObjectProvider<PostgresDlqWriter> dlqProvider = mock(ObjectProvider.class);
        when(dlqProvider.getIfAvailable()).thenReturn(postgresDlqWriter);

        CommonErrorHandler errorHandler = kafkaConsumerConfig.kafkaDlqErrorHandler(dlqProvider);
        assertNotNull(errorHandler);

        ConsumerFactory<String, byte[]> consumerFactory = mock(ConsumerFactory.class);
        ConcurrentKafkaListenerContainerFactory<String, byte[]> factory =
                kafkaConsumerConfig.kafkaListenerContainerFactory(consumerFactory, errorHandler);

        assertNotNull(factory);
        assertEquals(consumerFactory, factory.getConsumerFactory());
        assertNotNull(factory.getContainerProperties());
    }
}
