package com.payflow.notification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;

import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest
public class NotificationApplicationTest {

    @MockBean
    private ConsumerFactory<String, byte[]> consumerFactory;

    @MockBean
    private KafkaTemplate<String, byte[]> kafkaTemplate;

    @Test
    @DisplayName("Notification application context loads successfully")
    void contextLoads() {
        assertNotNull(consumerFactory);
    }
}
