package com.payflow.payment.usecase;

import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.port.PaymentRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Task 53: Comprehensive Unit Test for SagaRecoveryJob.
 *
 * Verifies:
 * 1. Finds and recovers stuck CREATED payments older than 5 minutes.
 * 2. Resumes stuck DEBITING / forward payments.
 * 3. Resumes stuck FAILED / COMPENSATING payments.
 * 4. Idempotent re-execution safety.
 * 5. Prometheus counter increments (payflow.saga.recovery.total).
 * 6. Error handling and resilience when exceptions occur.
 */
@ExtendWith(MockitoExtension.class)
public class SagaRecoveryJobTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private SagaOrchestrator sagaOrchestrator;

    private MeterRegistry meterRegistry;
    private SagaRecoveryService sagaRecoveryService;
    private SagaRecoveryJob sagaRecoveryJob;

    private UUID sourceAccountId;
    private UUID destAccountId;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        sagaRecoveryService = new SagaRecoveryService(paymentRepository, sagaOrchestrator, meterRegistry);
        sagaRecoveryJob = new SagaRecoveryJob(sagaRecoveryService, 5);

        sourceAccountId = UUID.randomUUID();
        destAccountId = UUID.randomUUID();

        org.mockito.Mockito.lenient().when(paymentRepository.claimForRecovery(any(), org.mockito.ArgumentMatchers.anyInt(), any()))
                .thenReturn(1);
    }

    @Test
    @DisplayName("1. Finds and recovers stuck CREATED payments older than 5 minutes")
    void testRecoversStuckCreatedPayments() {
        Payment stuckCreatedPayment = new Payment(
                UUID.randomUUID(),
                "idem-created-1",
                sourceAccountId,
                destAccountId,
                5000L,
                "INR",
                "Stuck in CREATED"
        );
        stuckCreatedPayment.setStatus(PaymentStatus.CREATED);

        when(paymentRepository.findStuckPayments(any(), any()))
                .thenReturn(List.of(stuckCreatedPayment));

        int recovered = sagaRecoveryJob.runRecovery();

        assertEquals(1, recovered);
        verify(sagaOrchestrator, times(1)).executePayment(stuckCreatedPayment);
        verify(sagaOrchestrator, never()).compensate(any(), any(int.class));

        // Verify Prometheus metric increment
        Counter successCounter = meterRegistry.find("payflow.saga.recovery.total")
                .tag("result", "success")
                .counter();
        assertNotNull(successCounter);
        assertEquals(1.0, successCounter.count());
    }

    @Test
    @DisplayName("2. Resumes stuck DEBITING payments forward to completion")
    void testResumesStuckDebitingPayments() {
        Payment stuckDebitingPayment = new Payment(
                UUID.randomUUID(),
                "idem-debiting-1",
                sourceAccountId,
                destAccountId,
                7500L,
                "INR",
                "Stuck in DEBITING"
        );
        stuckDebitingPayment.setStatus(PaymentStatus.DEBITING);

        when(paymentRepository.findStuckPayments(any(), any()))
                .thenReturn(List.of(stuckDebitingPayment));

        int recovered = sagaRecoveryJob.runRecovery();

        assertEquals(1, recovered);
        verify(sagaOrchestrator, times(1)).executePayment(stuckDebitingPayment);

        Counter successCounter = meterRegistry.find("payflow.saga.recovery.total")
                .tag("result", "success")
                .counter();
        assertNotNull(successCounter);
        assertEquals(1.0, successCounter.count());
    }

    @Test
    @DisplayName("3. Resumes stuck FAILED or COMPENSATING payments via compensation drive")
    void testResumesStuckCompensatingPayments() {
        Payment stuckFailedPayment = new Payment(
                UUID.randomUUID(),
                "idem-failed-1",
                sourceAccountId,
                destAccountId,
                3000L,
                "INR",
                "Stuck in FAILED"
        );
        stuckFailedPayment.setStatus(PaymentStatus.FAILED);

        Payment stuckCompensatingPayment = new Payment(
                UUID.randomUUID(),
                "idem-comp-1",
                sourceAccountId,
                destAccountId,
                4000L,
                "INR",
                "Stuck in COMPENSATING"
        );
        stuckCompensatingPayment.setStatus(PaymentStatus.COMPENSATING);

        when(paymentRepository.findStuckPayments(any(), any()))
                .thenReturn(List.of(stuckFailedPayment, stuckCompensatingPayment));

        int recovered = sagaRecoveryJob.runRecovery();

        assertEquals(2, recovered);
        verify(sagaOrchestrator, times(1)).compensate(stuckFailedPayment, 5);
        verify(sagaOrchestrator, times(1)).compensate(stuckCompensatingPayment, 5);
        verify(sagaOrchestrator, never()).executePayment(any());

        Counter successCounter = meterRegistry.find("payflow.saga.recovery.total")
                .tag("result", "success")
                .counter();
        assertNotNull(successCounter);
        assertEquals(2.0, successCounter.count());
    }

    @Test
    @DisplayName("4. Idempotent re-execution safety across multiple scheduled sweeps")
    void testIdempotentRepeatedExecution() {
        Payment p1 = new Payment(UUID.randomUUID(), "idem-repeat-1", sourceAccountId, destAccountId, 2000L, "INR", "Repeat test");
        p1.setStatus(PaymentStatus.HOLDING);

        when(paymentRepository.findStuckPayments(any(), any()))
                .thenReturn(List.of(p1))
                .thenReturn(Collections.emptyList());

        // First execution finds and recovers payment
        int sweep1 = sagaRecoveryJob.runRecovery();
        assertEquals(1, sweep1);

        // Second execution finds 0 payments (already healed or transitioned)
        int sweep2 = sagaRecoveryJob.runRecovery();
        assertEquals(0, sweep2);

        verify(sagaOrchestrator, times(1)).executePayment(p1);
    }

    @Test
    @DisplayName("5. Error resilience: records failure metric and does not crash when single payment recovery throws")
    void testErrorResilienceAndErrorMetricIncrement() {
        Payment failingPayment = new Payment(UUID.randomUUID(), "idem-err-1", sourceAccountId, destAccountId, 1000L, "INR", "Err test");
        failingPayment.setStatus(PaymentStatus.CREATED);

        Payment successfulPayment = new Payment(UUID.randomUUID(), "idem-succ-1", sourceAccountId, destAccountId, 2000L, "INR", "Succ test");
        successfulPayment.setStatus(PaymentStatus.CREATED);

        when(paymentRepository.findStuckPayments(any(), any()))
                .thenReturn(List.of(failingPayment, successfulPayment));

        doThrow(new RuntimeException("Transient cluster connection drop"))
                .when(sagaOrchestrator).executePayment(failingPayment);

        int recovered = sagaRecoveryJob.runRecovery();

        assertEquals(1, recovered);
        verify(sagaOrchestrator, times(1)).executePayment(failingPayment);
        verify(sagaOrchestrator, times(1)).executePayment(successfulPayment);

        Counter successCounter = meterRegistry.find("payflow.saga.recovery.total")
                .tag("result", "success")
                .counter();
        assertNotNull(successCounter);
        assertEquals(1.0, successCounter.count());

        Counter errorCounter = meterRegistry.find("payflow.saga.recovery.total")
                .tag("result", "error")
                .counter();
        assertNotNull(errorCounter);
        assertEquals(1.0, errorCounter.count());
    }

    @Test
    @DisplayName("6. Verifies 5-minute threshold configuration")
    void testThresholdConfiguration() {
        assertEquals(Duration.ofMinutes(5), sagaRecoveryJob.getStuckThreshold());

        SagaRecoveryJob customJob = new SagaRecoveryJob(sagaRecoveryService, 10);
        assertEquals(Duration.ofMinutes(10), customJob.getStuckThreshold());
    }
}
