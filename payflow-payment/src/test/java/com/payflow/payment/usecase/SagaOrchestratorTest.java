package com.payflow.payment.usecase;

import com.payflow.common.error.PayFlowException;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentEvent;
import com.payflow.payment.domain.PaymentStateMachineConfig;
import com.payflow.payment.domain.PaymentStateMachineFactory;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.domain.SagaStep;
import com.payflow.payment.domain.StepName;
import com.payflow.payment.domain.StepStatus;
import com.payflow.payment.port.AccountServicePort;
import com.payflow.payment.port.LedgerServicePort;
import com.payflow.payment.port.PaymentRepository;
import com.payflow.payment.port.SagaStepRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(classes = {PaymentStateMachineConfig.class, PaymentStateMachineFactory.class})
public class SagaOrchestratorTest {

    @Autowired
    private PaymentStateMachineFactory stateMachineFactory;

    @MockBean
    private PaymentRepository paymentRepository;

    @MockBean
    private SagaStepRepository sagaStepRepository;

    @MockBean
    private AccountServicePort accountServicePort;

    @MockBean
    private LedgerServicePort ledgerServicePort;

    private SagaOrchestrator sagaOrchestrator;

    private UUID paymentId;
    private UUID sourceAccountId;
    private UUID destAccountId;
    private List<SagaStep> stepsStore;

    @BeforeEach
    void setUp() {
        sagaOrchestrator = new SagaOrchestrator(
                paymentRepository,
                sagaStepRepository,
                accountServicePort,
                ledgerServicePort,
                stateMachineFactory,
                new SimpleMeterRegistry()
        );

        paymentId = UUID.randomUUID();
        sourceAccountId = UUID.randomUUID();
        destAccountId = UUID.randomUUID();
        stepsStore = new ArrayList<>();

        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        when(sagaStepRepository.findByPaymentId(paymentId)).thenAnswer(inv -> stepsStore);

        doAnswer(inv -> {
            List<SagaStep> steps = inv.getArgument(1);
            stepsStore.clear();
            for (int i = 0; i < steps.size(); i++) {
                SagaStep s = steps.get(i);
                s.setId((long) (i + 1));
                stepsStore.add(s);
            }
            return null;
        }).when(sagaStepRepository).createSteps(eq(paymentId), anyList());

        when(sagaStepRepository.save(any(SagaStep.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("executePayment: happy path executes all 5 steps in order to COMPLETED")
    void testExecutePayment_HappyPath() {
        Payment payment = new Payment(paymentId, "idem-100", sourceAccountId, destAccountId, 5000L, "INR", "Test");

        Payment result = sagaOrchestrator.executePayment(payment);

        assertNotNull(result);
        assertEquals(PaymentStatus.COMPLETED, result.getStatus());

        verify(accountServicePort).holdFunds(sourceAccountId, paymentId, 5000L, "INR");
        verify(accountServicePort).debitAccount(sourceAccountId, paymentId, 5000L, "INR");
        verify(ledgerServicePort).postTransaction(paymentId, sourceAccountId, destAccountId, 5000L, "INR", "idem-100");

        // Verify no compensations were executed
        verify(accountServicePort, never()).releaseFunds(any(), any());
        verify(accountServicePort, never()).reverseDebit(any(), any());
        verify(ledgerServicePort, never()).reverseTransaction(any(), any());
    }

    @Test
    @DisplayName("executePayment: Step 1 (VALIDATE) failure transitions to COMPENSATED without calling ports")
    void testExecutePayment_ValidationFailure() {
        // Invalid payment with zero amount
        Payment payment = new Payment(paymentId, "idem-101", sourceAccountId, destAccountId, 0L, "INR", "Invalid");

        Payment result = sagaOrchestrator.executePayment(payment);

        assertEquals(PaymentStatus.COMPENSATED, result.getStatus());

        verify(accountServicePort, never()).holdFunds(any(), any(), anyLong(), anyString());
        verify(accountServicePort, never()).debitAccount(any(), any(), anyLong(), anyString());
        verify(ledgerServicePort, never()).postTransaction(any(), any(), any(), anyLong(), anyString(), anyString());
    }

    @Test
    @DisplayName("executePayment: Step 2 (HOLD) failure triggers compensation with no prior compensable steps")
    void testExecutePayment_HoldFailure() {
        Payment payment = new Payment(paymentId, "idem-102", sourceAccountId, destAccountId, 5000L, "INR", "Hold fail");
        doThrow(PayFlowException.insufficientFunds("Insufficient balance"))
                .when(accountServicePort).holdFunds(sourceAccountId, paymentId, 5000L, "INR");

        Payment result = sagaOrchestrator.executePayment(payment);

        assertEquals(PaymentStatus.COMPENSATED, result.getStatus());

        verify(accountServicePort).holdFunds(sourceAccountId, paymentId, 5000L, "INR");
        verify(accountServicePort, never()).debitAccount(any(), any(), anyLong(), anyString());
        verify(ledgerServicePort, never()).postTransaction(any(), any(), any(), anyLong(), anyString(), anyString());
        // Since hold failed, releaseFunds is not called because HOLD step was not COMPLETED
        verify(accountServicePort, never()).releaseFunds(any(), any());
    }

    @Test
    @DisplayName("executePayment: Step 3 (DEBIT) failure triggers compensation of Step 2 (releaseFunds)")
    void testExecutePayment_DebitFailure_CompensatesHold() {
        Payment payment = new Payment(paymentId, "idem-103", sourceAccountId, destAccountId, 5000L, "INR", "Debit fail");
        doThrow(new RuntimeException("Debit network error"))
                .when(accountServicePort).debitAccount(sourceAccountId, paymentId, 5000L, "INR");

        Payment result = sagaOrchestrator.executePayment(payment);

        assertEquals(PaymentStatus.COMPENSATED, result.getStatus());

        // Step 2 was completed, so compensation must call releaseFunds
        verify(accountServicePort).holdFunds(sourceAccountId, paymentId, 5000L, "INR");
        verify(accountServicePort).debitAccount(sourceAccountId, paymentId, 5000L, "INR");
        verify(accountServicePort).releaseFunds(sourceAccountId, paymentId);
        verify(ledgerServicePort, never()).postTransaction(any(), any(), any(), anyLong(), anyString(), anyString());
    }

    @Test
    @DisplayName("executePayment: Step 4 (CREDIT) failure triggers reverseDebit and releaseFunds in order")
    void testExecutePayment_CreditFailure_CompensatesDebitAndHold() {
        Payment payment = new Payment(paymentId, "idem-104", sourceAccountId, destAccountId, 5000L, "INR", "Credit fail");
        doThrow(new RuntimeException("Ledger unavailable"))
                .when(ledgerServicePort).postTransaction(paymentId, sourceAccountId, destAccountId, 5000L, "INR", "idem-104");

        Payment result = sagaOrchestrator.executePayment(payment);

        assertEquals(PaymentStatus.COMPENSATED, result.getStatus());

        // Steps 2 & 3 completed, so compensation must reverseDebit and releaseFunds
        verify(accountServicePort).holdFunds(sourceAccountId, paymentId, 5000L, "INR");
        verify(accountServicePort).debitAccount(sourceAccountId, paymentId, 5000L, "INR");
        verify(ledgerServicePort).postTransaction(paymentId, sourceAccountId, destAccountId, 5000L, "INR", "idem-104");

        verify(accountServicePort).reverseDebit(sourceAccountId, paymentId);
        verify(accountServicePort).releaseFunds(sourceAccountId, paymentId);
    }

    @Test
    @DisplayName("executePayment: skips already COMPLETED steps on recovery / redelivery")
    void testExecutePayment_SkipsCompletedSteps() {
        Payment payment = new Payment(paymentId, "idem-105", sourceAccountId, destAccountId, 5000L, "INR", "Recovery");
        payment.setStatus(PaymentStatus.DEBITING);

        // Seed steps where VALIDATE and HOLD are already COMPLETED
        SagaStep step1 = new SagaStep(paymentId, StepName.VALIDATE, 1);
        step1.complete();
        SagaStep step2 = new SagaStep(paymentId, StepName.HOLD, 2);
        step2.complete();
        SagaStep step3 = new SagaStep(paymentId, StepName.DEBIT, 3);
        SagaStep step4 = new SagaStep(paymentId, StepName.CREDIT, 4);
        SagaStep step5 = new SagaStep(paymentId, StepName.CONFIRM, 5);

        when(sagaStepRepository.findByPaymentId(paymentId)).thenReturn(List.of(step1, step2, step3, step4, step5));

        Payment result = sagaOrchestrator.executePayment(payment);

        assertEquals(PaymentStatus.COMPLETED, result.getStatus());

        // Step 2 was already COMPLETED, so holdFunds should not be invoked again
        verify(accountServicePort, never()).holdFunds(any(), any(), anyLong(), anyString());
        // Step 3 and 4 should be executed
        verify(accountServicePort).debitAccount(sourceAccountId, paymentId, 5000L, "INR");
        verify(ledgerServicePort).postTransaction(paymentId, sourceAccountId, destAccountId, 5000L, "INR", "idem-105");
    }
}

