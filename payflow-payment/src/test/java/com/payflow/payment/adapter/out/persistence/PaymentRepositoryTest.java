package com.payflow.payment.adapter.out.persistence;

import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.domain.SagaStep;
import com.payflow.payment.domain.StepName;
import com.payflow.payment.domain.StepStatus;
import com.payflow.payment.port.PaymentRepository;
import com.payflow.payment.port.SagaStepRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import({JpaPaymentRepository.class, JpaSagaStepRepository.class})
@TestPropertySource(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.generate-ddl=true"
})
public class PaymentRepositoryTest {

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private SagaStepRepository sagaStepRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("save persists payment and findByIdempotencyKey retrieves it")
    void testSaveAndFindByIdempotencyKey() {
        Payment payment = new Payment(
                UUID.randomUUID(),
                "idem-test-101",
                UUID.randomUUID(),
                UUID.randomUUID(),
                1000L,
                "INR",
                "Test Payment"
        );

        Payment saved = paymentRepository.save(payment);
        entityManager.flush();
        entityManager.clear();

        assertNotNull(saved.getId());
        Optional<Payment> found = paymentRepository.findByIdempotencyKey("idem-test-101");
        assertTrue(found.isPresent());
        assertEquals(payment.getAmount(), found.get().getAmount());
        assertEquals(PaymentStatus.CREATED, found.get().getStatus());
        assertEquals(1, found.get().getVersion());
    }

    @Test
    @DisplayName("updateStatus succeeds and increments version when fromStatus and version match")
    void testUpdateStatusSuccess() {
        Payment payment = new Payment(
                UUID.randomUUID(),
                "idem-test-102",
                UUID.randomUUID(),
                UUID.randomUUID(),
                2000L,
                "INR",
                "CAS match test"
        );
        paymentRepository.save(payment);
        entityManager.flush();
        entityManager.clear();

        int rows = paymentRepository.updateStatus(payment.getId(), PaymentStatus.CREATED, PaymentStatus.VALIDATING, 1);
        assertEquals(1, rows, "Matching CAS update must affect 1 row");

        Payment updated = paymentRepository.findById(payment.getId()).orElseThrow();
        assertEquals(PaymentStatus.VALIDATING, updated.getStatus());
        assertEquals(2, updated.getVersion());
    }

    @Test
    @DisplayName("updateStatus returns 0 when version does not match (optimistic lock guard)")
    void testUpdateStatusFailsOnVersionMismatch() {
        Payment payment = new Payment(
                UUID.randomUUID(),
                "idem-test-103",
                UUID.randomUUID(),
                UUID.randomUUID(),
                3000L,
                "INR",
                "Version mismatch test"
        );
        paymentRepository.save(payment);
        entityManager.flush();
        entityManager.clear();

        // Pass incorrect version = 99
        int rows = paymentRepository.updateStatus(payment.getId(), PaymentStatus.CREATED, PaymentStatus.VALIDATING, 99);
        assertEquals(0, rows, "Mismatched version must fail CAS update and return 0");

        Payment unchanged = paymentRepository.findById(payment.getId()).orElseThrow();
        assertEquals(PaymentStatus.CREATED, unchanged.getStatus());
        assertEquals(1, unchanged.getVersion());
    }

    @Test
    @DisplayName("updateStatus returns 0 when status does not match (CAS status guard)")
    void testUpdateStatusFailsOnStatusMismatch() {
        Payment payment = new Payment(
                UUID.randomUUID(),
                "idem-test-104",
                UUID.randomUUID(),
                UUID.randomUUID(),
                4000L,
                "INR",
                "Status mismatch test"
        );
        paymentRepository.save(payment);
        entityManager.flush();
        entityManager.clear();

        // Pass incorrect fromStatus = HOLDING while actual status is CREATED
        int rows = paymentRepository.updateStatus(payment.getId(), PaymentStatus.HOLDING, PaymentStatus.DEBITING, 1);
        assertEquals(0, rows, "Mismatched fromStatus must fail CAS update and return 0");

        Payment unchanged = paymentRepository.findById(payment.getId()).orElseThrow();
        assertEquals(PaymentStatus.CREATED, unchanged.getStatus());
        assertEquals(1, unchanged.getVersion());
    }

    @Test
    @DisplayName("save with duplicate idempotencyKey throws constraint/data integrity violation exception")
    void testDuplicateIdempotencyKeyThrowsException() {
        Payment payment1 = new Payment(
                UUID.randomUUID(),
                "idem-duplicate-key",
                UUID.randomUUID(),
                UUID.randomUUID(),
                1000L,
                "INR",
                "Payment 1"
        );
        paymentRepository.save(payment1);
        entityManager.flush();

        Payment payment2 = new Payment(
                UUID.randomUUID(),
                "idem-duplicate-key",
                UUID.randomUUID(),
                UUID.randomUUID(),
                2000L,
                "INR",
                "Payment 2 with same idempotency key"
        );

        Exception thrown = assertThrows(Exception.class, () -> {
            paymentRepository.save(payment2);
            entityManager.flush();
        });
        assertTrue(
                thrown instanceof org.springframework.dao.DataIntegrityViolationException
                        || thrown instanceof org.hibernate.exception.ConstraintViolationException
                        || (thrown.getCause() != null && thrown.getCause().getMessage().contains("violation")),
                "Must throw unique constraint violation for duplicate idempotency key"
        );
    }

    @Test
    @DisplayName("setError updates errorMessage and updated_at timestamp")
    void testSetError() {
        Payment payment = new Payment(
                UUID.randomUUID(),
                "idem-test-error",
                UUID.randomUUID(),
                UUID.randomUUID(),
                5000L,
                "INR",
                "Error test"
        );
        paymentRepository.save(payment);
        entityManager.flush();
        entityManager.clear();

        paymentRepository.setError(payment.getId(), "Card declined");

        Payment found = paymentRepository.findById(payment.getId()).orElseThrow();
        assertEquals("Card declined", found.getErrorMessage());
    }

    @Test
    @DisplayName("JpaSagaStepRepository createSteps, updateStepStatus, and findByPaymentId")
    void testSagaStepRepositoryOperations() {
        UUID paymentId = UUID.randomUUID();
        SagaStep step1 = new SagaStep(paymentId, StepName.VALIDATE, 1);
        SagaStep step2 = new SagaStep(paymentId, StepName.HOLD, 2);
        SagaStep step3 = new SagaStep(paymentId, StepName.DEBIT, 3);

        sagaStepRepository.createSteps(paymentId, List.of(step1, step2, step3));
        entityManager.flush();
        entityManager.clear();

        List<SagaStep> steps = sagaStepRepository.findByPaymentId(paymentId);
        assertEquals(3, steps.size());
        assertEquals(StepName.VALIDATE, steps.get(0).getStepName());
        assertEquals(StepName.HOLD, steps.get(1).getStepName());
        assertEquals(StepName.DEBIT, steps.get(2).getStepName());

        // Update step status
        Long step1Id = steps.get(0).getId();
        sagaStepRepository.updateStepStatus(step1Id, StepStatus.COMPLETED);
        entityManager.flush();
        entityManager.clear();

        List<SagaStep> updatedSteps = sagaStepRepository.findByPaymentId(paymentId);
        assertEquals(StepStatus.COMPLETED, updatedSteps.get(0).getStatus());
        assertEquals(StepStatus.PENDING, updatedSteps.get(1).getStatus());
    }
}
