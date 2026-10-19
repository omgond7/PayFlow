package com.payflow.payment.usecase;

import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.OutboxWriter;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.port.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private OutboxWriter outboxWriter;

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
    @DisplayName("createPayment: creates payment and records saga.start outbox event")
    void testCreatePayment_Success() {
        when(paymentRepository.findByIdempotencyKey("idem-test-1")).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        Payment payment = paymentService.createPayment(
                "idem-test-1",
                sourceAccountId,
                destAccountId,
                5000L,
                "INR",
                "Dinner split",
                "{\"tag\":\"food\"}"
        );

        assertNotNull(payment);
        assertEquals(PaymentStatus.CREATED, payment.getStatus());
        assertEquals("idem-test-1", payment.getIdempotencyKey());
        assertEquals(sourceAccountId, payment.getSourceAccountId());
        assertEquals(destAccountId, payment.getDestAccountId());
        assertEquals(5000L, payment.getAmount());
        assertEquals("INR", payment.getCurrency());

        verify(paymentRepository).save(any(Payment.class));
        verify(outboxWriter).insertEvent(eq("payment"), eq(payment.getId().toString()), eq("saga.start"), any());
    }

    @Test
    @DisplayName("createPayment: duplicate idempotency key returns existing payment without outbox insert")
    void testCreatePayment_IdempotentReplay() {
        UUID existingId = UUID.randomUUID();
        Payment existingPayment = new Payment(existingId, "idem-test-2", sourceAccountId, destAccountId, 5000L, "INR", "Existing");
        when(paymentRepository.findByIdempotencyKey("idem-test-2")).thenReturn(Optional.of(existingPayment));

        Payment result = paymentService.createPayment(
                "idem-test-2",
                sourceAccountId,
                destAccountId,
                5000L,
                "INR",
                "Duplicate call",
                null
        );

        assertEquals(existingPayment, result);
        verify(paymentRepository, never()).save(any());
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("createPayment: negative or zero amount throws VALIDATION_ERROR")
    void testCreatePayment_NegativeAmount() {
        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                paymentService.createPayment("idem-test-3", sourceAccountId, destAccountId, 0L, "INR", null, null));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());

        PayFlowException ex2 = assertThrows(PayFlowException.class, () ->
                paymentService.createPayment("idem-test-3", sourceAccountId, destAccountId, -100L, "INR", null, null));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex2.getCode());
    }

    @Test
    @DisplayName("createPayment: identical source and dest accounts throw VALIDATION_ERROR")
    void testCreatePayment_SameAccount() {
        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                paymentService.createPayment("idem-test-4", sourceAccountId, sourceAccountId, 1000L, "INR", null, null));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
    }

    @Test
    @DisplayName("createPayment: invalid currency length throws VALIDATION_ERROR")
    void testCreatePayment_InvalidCurrency() {
        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                paymentService.createPayment("idem-test-5", sourceAccountId, destAccountId, 1000L, "US", null, null));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
    }

    @Test
    @DisplayName("createPayment: blank idempotency key throws VALIDATION_ERROR")
    void testCreatePayment_BlankIdempotencyKey() {
        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                paymentService.createPayment("   ", sourceAccountId, destAccountId, 1000L, "INR", null, null));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
    }

    @Test
    @DisplayName("getPayment: retrieves payment by ID or throws NOT_FOUND")
    void testGetPayment() {
        UUID paymentId = UUID.randomUUID();
        Payment payment = new Payment(paymentId, "idem-test-6", sourceAccountId, destAccountId, 2000L, "INR", null);
        when(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment));

        Payment result = paymentService.getPayment(paymentId);
        assertEquals(payment, result);

        UUID nonExistentId = UUID.randomUUID();
        when(paymentRepository.findById(nonExistentId)).thenReturn(Optional.empty());
        PayFlowException ex = assertThrows(PayFlowException.class, () -> paymentService.getPayment(nonExistentId));
        assertEquals(ErrorCode.NOT_FOUND, ex.getCode());
    }

    @Test
    @DisplayName("getPaymentByIdempotencyKey: retrieves payment or throws NOT_FOUND")
    void testGetPaymentByIdempotencyKey() {
        Payment payment = new Payment(UUID.randomUUID(), "idem-test-7", sourceAccountId, destAccountId, 2000L, "INR", null);
        when(paymentRepository.findByIdempotencyKey("idem-test-7")).thenReturn(Optional.of(payment));

        Payment result = paymentService.getPaymentByIdempotencyKey("idem-test-7");
        assertEquals(payment, result);

        when(paymentRepository.findByIdempotencyKey("unknown-key")).thenReturn(Optional.empty());
        PayFlowException ex = assertThrows(PayFlowException.class, () -> paymentService.getPaymentByIdempotencyKey("unknown-key"));
        assertEquals(ErrorCode.NOT_FOUND, ex.getCode());
    }

    @Test
    @DisplayName("createAndExecutePayment: executes saga synchronously to terminal state")
    void testCreateAndExecutePayment_ExecutesSagaSynchronously() {
        SagaOrchestrator orchestrator = org.mockito.Mockito.mock(SagaOrchestrator.class);
        PaymentService serviceWithOrchestrator = new PaymentService(paymentRepository, outboxWriter, orchestrator);

        when(paymentRepository.findByIdempotencyKey("idem-sync-1")).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        Payment completedPayment = new Payment(UUID.randomUUID(), "idem-sync-1", sourceAccountId, destAccountId, 1000L, "USD", null);
        completedPayment.setStatus(PaymentStatus.COMPLETED);
        when(orchestrator.executePayment(any(Payment.class))).thenReturn(completedPayment);

        Payment result = serviceWithOrchestrator.createAndExecutePayment(
                "idem-sync-1", sourceAccountId, destAccountId, 1000L, "USD", "test sync", null);

        assertNotNull(result);
        assertEquals(PaymentStatus.COMPLETED, result.getStatus());
        verify(orchestrator).executePayment(any(Payment.class));
    }

    @Test
    @DisplayName("createPayment: with SagaOrchestrator triggers async execution")
    void testCreatePayment_TriggersSagaAsync() throws Exception {
        SagaOrchestrator orchestrator = org.mockito.Mockito.mock(SagaOrchestrator.class);
        PaymentService serviceWithOrchestrator = new PaymentService(paymentRepository, outboxWriter, orchestrator);

        when(paymentRepository.findByIdempotencyKey("idem-async-1")).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        Payment result = serviceWithOrchestrator.createPayment(
                "idem-async-1", sourceAccountId, destAccountId, 1000L, "USD", "test async", null);

        assertNotNull(result);
        assertEquals(PaymentStatus.CREATED, result.getStatus());

        // Wait briefly for virtual thread execution
        org.awaitility.Awaitility.await()
                .atMost(java.time.Duration.ofSeconds(2))
                .untilAsserted(() -> verify(orchestrator).executePayment(any(Payment.class)));
    }
}
