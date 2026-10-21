package com.payflow.payment.adapter.out.persistence;

import com.payflow.payment.PaymentApplication;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.domain.SagaStep;
import com.payflow.payment.domain.StepName;
import com.payflow.payment.domain.StepStatus;
import com.payflow.payment.port.PaymentRepository;
import com.payflow.payment.port.SagaStepRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 41: Integration Tests for PaymentRepository with real PostgreSQL via Testcontainers.
 * Tests CAS, optimistic locking, idempotency key unique constraints, and saga step persistence.
 */
@SpringBootTest(classes = PaymentApplication.class)
@Testcontainers(disabledWithoutDocker = true)
public class PaymentRepositoryPostgresIntegrationTest {

    @Container
    @SuppressWarnings("resource")
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("payflow_payment_test")
            .withUsername("payflow")
            .withPassword("payflow_test");

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private SagaStepRepository sagaStepRepository;

    @Nested
    @DisplayName("Payment Persistence & Idempotency Key Tests")
    class IdempotencyAndPersistenceTests {

        @Test
        @DisplayName("1. Save persists payment and findById / findByIdempotencyKey retrieves it from PostgreSQL")
        void testSaveAndFindPayment() {
            UUID paymentId = UUID.randomUUID();
            String idemKey = "pg-idem-" + UUID.randomUUID();
            UUID sourceId = UUID.randomUUID();
            UUID destId = UUID.randomUUID();

            Payment payment = new Payment(
                    paymentId,
                    idemKey,
                    sourceId,
                    destId,
                    7500L,
                    "INR",
                    "Postgres Integration Test"
            );

            Payment saved = paymentRepository.save(payment);
            assertNotNull(saved.getId());

            Optional<Payment> byId = paymentRepository.findById(paymentId);
            assertTrue(byId.isPresent());
            assertEquals(7500L, byId.get().getAmount());
            assertEquals(PaymentStatus.CREATED, byId.get().getStatus());
            assertEquals(1, byId.get().getVersion());

            Optional<Payment> byIdem = paymentRepository.findByIdempotencyKey(idemKey);
            assertTrue(byIdem.isPresent());
            assertEquals(paymentId, byIdem.get().getId());
        }

        @Test
        @DisplayName("2. Unique constraint violation on duplicate idempotency key in PostgreSQL")
        void testDuplicateIdempotencyKeyConflict() {
            String duplicateKey = "pg-dup-" + UUID.randomUUID();

            Payment payment1 = new Payment(
                    UUID.randomUUID(),
                    duplicateKey,
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    1000L,
                    "INR",
                    "Original Payment"
            );
            paymentRepository.save(payment1);

            Payment payment2 = new Payment(
                    UUID.randomUUID(),
                    duplicateKey,
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    2000L,
                    "INR",
                    "Conflicting Payment"
            );

            assertThrows(DataIntegrityViolationException.class, () -> {
                paymentRepository.save(payment2);
            });
        }
    }

    @Nested
    @DisplayName("Compare-And-Swap (CAS) & Optimistic Locking Tests")
    class CasAndOptimisticLockingTests {

        @Test
        @DisplayName("3. CAS updateStatus succeeds when fromStatus and version match")
        void testCasUpdateStatusSuccess() {
            UUID paymentId = UUID.randomUUID();
            Payment payment = new Payment(
                    paymentId,
                    "pg-cas-success-" + UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    3000L,
                    "INR",
                    "CAS success"
            );
            paymentRepository.save(payment);

            int rowsUpdated = paymentRepository.updateStatus(paymentId, PaymentStatus.CREATED, PaymentStatus.VALIDATING, 1);
            assertEquals(1, rowsUpdated, "CAS update must update 1 row on matching status and version");

            Payment updated = paymentRepository.findById(paymentId).orElseThrow();
            assertEquals(PaymentStatus.VALIDATING, updated.getStatus());
            assertEquals(2, updated.getVersion());
        }

        @Test
        @DisplayName("4. CAS updateStatus returns 0 on version mismatch (optimistic locking guard)")
        void testCasUpdateStatusFailsOnVersionMismatch() {
            UUID paymentId = UUID.randomUUID();
            Payment payment = new Payment(
                    paymentId,
                    "pg-cas-ver-mismatch-" + UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    4000L,
                    "INR",
                    "Version mismatch"
            );
            paymentRepository.save(payment);

            // Stale version = 99
            int rowsUpdated = paymentRepository.updateStatus(paymentId, PaymentStatus.CREATED, PaymentStatus.VALIDATING, 99);
            assertEquals(0, rowsUpdated, "CAS update must reject update with stale version");

            Payment unchanged = paymentRepository.findById(paymentId).orElseThrow();
            assertEquals(PaymentStatus.CREATED, unchanged.getStatus());
            assertEquals(1, unchanged.getVersion());
        }

        @Test
        @DisplayName("5. CAS updateStatus returns 0 on fromStatus mismatch (status guard)")
        void testCasUpdateStatusFailsOnStatusMismatch() {
            UUID paymentId = UUID.randomUUID();
            Payment payment = new Payment(
                    paymentId,
                    "pg-cas-status-mismatch-" + UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    5000L,
                    "INR",
                    "Status mismatch"
            );
            paymentRepository.save(payment);

            // Stale fromStatus = HOLDING (actual is CREATED)
            int rowsUpdated = paymentRepository.updateStatus(paymentId, PaymentStatus.HOLDING, PaymentStatus.DEBITING, 1);
            assertEquals(0, rowsUpdated, "CAS update must reject update with mismatched fromStatus");

            Payment unchanged = paymentRepository.findById(paymentId).orElseThrow();
            assertEquals(PaymentStatus.CREATED, unchanged.getStatus());
            assertEquals(1, unchanged.getVersion());
        }
    }

    @Nested
    @DisplayName("Error Setting & Saga Step Operations")
    class ErrorAndSagaStepTests {

        @Test
        @DisplayName("6. setError updates errorMessage in PostgreSQL")
        void testSetError() {
            UUID paymentId = UUID.randomUUID();
            Payment payment = new Payment(
                    paymentId,
                    "pg-error-" + UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    2500L,
                    "INR",
                    "Error test"
            );
            paymentRepository.save(payment);

            paymentRepository.setError(paymentId, "Insufficient account balance");

            Payment found = paymentRepository.findById(paymentId).orElseThrow();
            assertEquals("Insufficient account balance", found.getErrorMessage());
        }

        @Test
        @DisplayName("7. JpaSagaStepRepository batch creation, query, and status update in PostgreSQL")
        void testSagaStepOperations() {
            UUID paymentId = UUID.randomUUID();
            // saga_steps.payment_id is a foreign key, so the parent payment must exist first
            paymentRepository.save(new Payment(
                    paymentId,
                    "pg-saga-" + UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    1000L,
                    "INR",
                    "Saga step test"
            ));

            SagaStep step1 = new SagaStep(paymentId, StepName.VALIDATE, 1);
            SagaStep step2 = new SagaStep(paymentId, StepName.HOLD, 2);
            SagaStep step3 = new SagaStep(paymentId, StepName.DEBIT, 3);
            SagaStep step4 = new SagaStep(paymentId, StepName.CREDIT, 4);
            SagaStep step5 = new SagaStep(paymentId, StepName.CONFIRM, 5);

            sagaStepRepository.createSteps(paymentId, List.of(step1, step2, step3, step4, step5));

            List<SagaStep> steps = sagaStepRepository.findByPaymentId(paymentId);
            assertEquals(5, steps.size());
            assertEquals(StepName.VALIDATE, steps.get(0).getStepName());
            assertEquals(StepStatus.PENDING, steps.get(0).getStatus());

            Long step1Id = steps.get(0).getId();
            sagaStepRepository.updateStepStatus(step1Id, StepStatus.COMPLETED);

            List<SagaStep> updated = sagaStepRepository.findByPaymentId(paymentId);
            assertEquals(StepStatus.COMPLETED, updated.get(0).getStatus());
            assertEquals(StepStatus.PENDING, updated.get(1).getStatus());
        }
    }
}
