package com.payflow.payment.usecase;

import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.OutboxEvent;
import com.payflow.common.outbox.OutboxWriter;
import com.payflow.payment.adapter.out.persistence.JpaPaymentRepository;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.port.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@EntityScan(basePackages = {"com.payflow.payment.domain", "com.payflow.common.outbox"})
@Import({JpaPaymentRepository.class, OutboxWriter.class})
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:payment_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_NAME=NULL",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.generate-ddl=true"
})
public class PaymentServiceIntegrationTest {

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private OutboxWriter outboxWriter;

    @Autowired
    private TestEntityManager entityManager;

    private PaymentService paymentService;

    private UUID sourceAccountId;
    private UUID destAccountId;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentService(paymentRepository, outboxWriter);
        sourceAccountId = UUID.randomUUID();
        destAccountId = UUID.randomUUID();
    }

    @Test
    @DisplayName("Create Payment End-to-End: saves payment and commits saga.start outbox event atomically")
    void testCreatePayment_AtomicOutboxPersistence() {
        String idempotencyKey = "idem-it-" + UUID.randomUUID();

        Payment payment = paymentService.createPayment(
                idempotencyKey,
                sourceAccountId,
                destAccountId,
                15000L,
                "INR",
                "Vendor payment",
                "{\"invoiceId\":\"INV-9901\"}"
        );

        assertNotNull(payment.getId());
        assertEquals(PaymentStatus.CREATED, payment.getStatus());
        assertEquals(15000L, payment.getAmount());

        entityManager.flush();
        entityManager.clear();

        // 1. Verify Payment entity was persisted
        Payment retrieved = paymentService.getPayment(payment.getId());
        assertNotNull(retrieved);
        assertEquals(payment.getId(), retrieved.getId());
        assertEquals(idempotencyKey, retrieved.getIdempotencyKey());
        assertEquals(PaymentStatus.CREATED, retrieved.getStatus());
        assertEquals(15000L, retrieved.getAmount());

        // 2. Verify OutboxEvent was persisted in the same transaction
        List<OutboxEvent> outboxEvents = entityManager.getEntityManager()
                .createQuery("SELECT o FROM OutboxEvent o WHERE o.aggregateId = :id", OutboxEvent.class)
                .setParameter("id", payment.getId().toString())
                .getResultList();

        assertEquals(1, outboxEvents.size());
        OutboxEvent event = outboxEvents.get(0);
        assertEquals("payment", event.getAggregateType());
        assertEquals(payment.getId().toString(), event.getAggregateId());
        assertEquals("saga.start", event.getEventType());
    }

    @Test
    @DisplayName("Idempotent replay: returns existing payment without creating new outbox event")
    void testCreatePayment_IdempotentReplay() {
        String idempotencyKey = "idem-it-" + UUID.randomUUID();

        Payment initial = paymentService.createPayment(
                idempotencyKey,
                sourceAccountId,
                destAccountId,
                5000L,
                "INR",
                "Initial",
                null
        );

        entityManager.flush();
        entityManager.clear();

        // Second call with same idempotency key
        Payment duplicate = paymentService.createPayment(
                idempotencyKey,
                sourceAccountId,
                destAccountId,
                5000L,
                "INR",
                "Duplicate call",
                null
        );

        assertEquals(initial.getId(), duplicate.getId());

        // Check outbox events count remains exactly 1
        List<OutboxEvent> outboxEvents = entityManager.getEntityManager()
                .createQuery("SELECT o FROM OutboxEvent o WHERE o.aggregateId = :id", OutboxEvent.class)
                .setParameter("id", initial.getId().toString())
                .getResultList();

        assertEquals(1, outboxEvents.size());
    }

    @Test
    @DisplayName("Validation failure: rejects invalid amounts and source==dest")
    void testValidationFailures() {
        assertThrows(PayFlowException.class, () ->
                paymentService.createPayment("key-1", sourceAccountId, destAccountId, -100L, "INR", null, null));

        assertThrows(PayFlowException.class, () ->
                paymentService.createPayment("key-2", sourceAccountId, sourceAccountId, 500L, "INR", null, null));
    }
}
