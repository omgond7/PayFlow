package com.payflow.payment.usecase;

import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.port.PaymentRepository;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class SagaRecoveryServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private SagaOrchestrator sagaOrchestrator;

    private SimpleMeterRegistry meterRegistry;
    private SagaRecoveryService recoveryService;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        recoveryService = new SagaRecoveryService(paymentRepository, sagaOrchestrator, meterRegistry);
    }

    @Test
    @DisplayName("recoverStuckPayments: returns 0 when no payments are stuck")
    void testRecoverStuckPayments_NoneStuck() {
        when(paymentRepository.findStuckPayments(any(), any())).thenReturn(Collections.emptyList());

        int recovered = recoveryService.recoverStuckPayments(Duration.ofSeconds(60));

        assertEquals(0, recovered);
        verify(sagaOrchestrator, never()).executePayment(any());
        verify(sagaOrchestrator, never()).compensate(any(), any(int.class));
    }

    @Test
    @DisplayName("recoverStuckPayments: claims lease and resumes forward execution for in-flight forward payments")
    void testRecoverStuckPayments_ResumesForwardPayments() {
        Payment p1 = new Payment(UUID.randomUUID(), "key-1", UUID.randomUUID(), UUID.randomUUID(), 1000L, "INR", "Stuck created");
        p1.setStatus(PaymentStatus.CREATED);

        Payment p2 = new Payment(UUID.randomUUID(), "key-2", UUID.randomUUID(), UUID.randomUUID(), 2000L, "INR", "Stuck holding");
        p2.setStatus(PaymentStatus.HOLDING);

        when(paymentRepository.findStuckPayments(any(), any())).thenReturn(List.of(p1, p2));
        when(paymentRepository.claimForRecovery(any(), anyInt(), any())).thenReturn(1);

        int recovered = recoveryService.recoverStuckPayments(Duration.ofSeconds(45));

        assertEquals(2, recovered);
        verify(paymentRepository).claimForRecovery(eq(p1.getId()), eq(p1.getVersion() - 1), any());
        verify(paymentRepository).claimForRecovery(eq(p2.getId()), eq(p2.getVersion() - 1), any());
        verify(sagaOrchestrator).executePayment(p1);
        verify(sagaOrchestrator).executePayment(p2);
        verify(sagaOrchestrator, never()).compensate(any(), any(int.class));
    }

    @Test
    @DisplayName("recoverStuckPayments: claims lease and resumes compensation for failed/compensating payments")
    void testRecoverStuckPayments_ResumesCompensations() {
        Payment p1 = new Payment(UUID.randomUUID(), "key-3", UUID.randomUUID(), UUID.randomUUID(), 3000L, "INR", "Stuck failed");
        p1.setStatus(PaymentStatus.FAILED);

        Payment p2 = new Payment(UUID.randomUUID(), "key-4", UUID.randomUUID(), UUID.randomUUID(), 4000L, "INR", "Stuck compensating");
        p2.setStatus(PaymentStatus.COMPENSATING);

        when(paymentRepository.findStuckPayments(any(), any())).thenReturn(List.of(p1, p2));
        when(paymentRepository.claimForRecovery(any(), anyInt(), any())).thenReturn(1);

        int recovered = recoveryService.recoverStuckPayments(Duration.ofSeconds(60));

        assertEquals(2, recovered);
        verify(sagaOrchestrator).compensate(p1, 5);
        verify(sagaOrchestrator).compensate(p2, 5);
        verify(sagaOrchestrator, never()).executePayment(any());
    }

    @Test
    @DisplayName("recoverStuckPayments: skips payment when concurrent recovery race causes claim to return 0")
    void testRecoverStuckPayments_ConcurrentRace_ClaimReturnsZero_Skips() {
        Payment p1 = new Payment(UUID.randomUUID(), "key-raced", UUID.randomUUID(), UUID.randomUUID(), 1000L, "INR", "Raced payment");
        p1.setStatus(PaymentStatus.CREATED);

        when(paymentRepository.findStuckPayments(any(), any())).thenReturn(List.of(p1));
        // Another recovery worker or active saga won the lease claim race (returns 0)
        when(paymentRepository.claimForRecovery(eq(p1.getId()), eq(p1.getVersion()), any())).thenReturn(0);

        int recovered = recoveryService.recoverStuckPayments(Duration.ofSeconds(60));

        assertEquals(0, recovered, "Must skip execution when lease claim fails");
        verify(sagaOrchestrator, never()).executePayment(any());
        verify(sagaOrchestrator, never()).compensate(any(), anyInt());
    }

    @Test
    @DisplayName("recoverStuckPayments: continues processing other payments if one fails")
    void testRecoverStuckPayments_ErrorResilience() {
        Payment p1 = new Payment(UUID.randomUUID(), "key-5", UUID.randomUUID(), UUID.randomUUID(), 1000L, "INR", "Failing payment");
        p1.setStatus(PaymentStatus.CREATED);

        Payment p2 = new Payment(UUID.randomUUID(), "key-6", UUID.randomUUID(), UUID.randomUUID(), 2000L, "INR", "Succeeding payment");
        p2.setStatus(PaymentStatus.CREATED);

        when(paymentRepository.findStuckPayments(any(), any())).thenReturn(List.of(p1, p2));
        when(paymentRepository.claimForRecovery(any(), anyInt(), any())).thenReturn(1);
        doThrow(new RuntimeException("Transient DB issue")).when(sagaOrchestrator).executePayment(p1);

        int recovered = recoveryService.recoverStuckPayments(Duration.ofSeconds(60));

        assertEquals(1, recovered);
        verify(sagaOrchestrator).executePayment(p1);
        verify(sagaOrchestrator).executePayment(p2);
    }
}
