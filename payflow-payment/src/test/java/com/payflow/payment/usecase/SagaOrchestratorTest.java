package com.payflow.payment.usecase;

import com.payflow.common.error.PayFlowException;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentEvent;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.statemachine.StateMachine;
import org.springframework.statemachine.config.StateMachineBuilder;
import org.springframework.statemachine.config.StateMachineFactory;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Task 40: Unit Tests for SagaOrchestrator with mocked ports using MockitoExtension.
 * Validates happy path, failure at each step, reverse compensation ordering, and edge cases.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class SagaOrchestratorTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private SagaStepRepository sagaStepRepository;

    @Mock
    private AccountServicePort accountServicePort;

    @Mock
    private LedgerServicePort ledgerServicePort;

    @Mock
    private com.payflow.common.outbox.OutboxWriter outboxWriter;

    private PaymentStateMachineFactory stateMachineFactory;
    private SimpleMeterRegistry meterRegistry;
    private SagaOrchestrator sagaOrchestrator;

    private UUID paymentId;
    private UUID sourceAccountId;
    private UUID destAccountId;
    private List<SagaStep> stepsStore;

    @BeforeEach
    void setUp() {
        stateMachineFactory = createRealStateMachineFactory();
        meterRegistry = new SimpleMeterRegistry();

        sagaOrchestrator = new SagaOrchestrator(
                paymentRepository,
                sagaStepRepository,
                accountServicePort,
                ledgerServicePort,
                stateMachineFactory,
                meterRegistry,
                outboxWriter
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

    @AfterEach
    void tearDown() {
        if (sagaOrchestrator != null) {
            sagaOrchestrator.destroy();
        }
    }

    @Nested
    @DisplayName("Happy Path Execution")
    class HappyPathTests {

        @Test
        @DisplayName("1. Happy path: executes all 6 steps in order (VALIDATE -> HOLD -> DEBIT -> CREDIT -> LEDGER -> CONFIRM) to COMPLETED")
        void testExecutePayment_HappyPath() {
            Payment payment = new Payment(paymentId, "idem-100", sourceAccountId, destAccountId, 5000L, "INR", "Test payment");

            Payment result = sagaOrchestrator.executePayment(payment);

            assertNotNull(result);
            assertEquals(PaymentStatus.COMPLETED, result.getStatus());
            assertNotNull(result.getCompletedAt());

            // Verify forward execution order
            InOrder inOrder = inOrder(accountServicePort, ledgerServicePort);
            inOrder.verify(accountServicePort).holdFunds(sourceAccountId, paymentId, 5000L, "INR");
            inOrder.verify(accountServicePort).debitAccount(sourceAccountId, paymentId, 5000L, "INR");
            inOrder.verify(accountServicePort).creditAccount(destAccountId, paymentId, 5000L, "INR");
            inOrder.verify(ledgerServicePort).postTransaction(paymentId, sourceAccountId, destAccountId, 5000L, "INR", "idem-100");

            // Verify no compensations were executed
            verify(accountServicePort, never()).releaseFunds(any(), any());
            verify(accountServicePort, never()).reverseDebit(any(), any());
            verify(accountServicePort, never()).reverseCredit(any(), any());
            verify(ledgerServicePort, never()).reverseTransaction(any(), any());

            // Completion is announced exactly once, and nothing claims compensation
            verify(outboxWriter).insertEvent(eq("payment"), eq(paymentId.toString()), eq("payment.completed"), any());
            verify(outboxWriter, never()).insertEvent(any(), any(), eq("payment.compensated"), any());

            // Verify metrics
            assertTrue(meterRegistry.find("payflow.saga.step.duration").tag("step", "CONFIRM").tag("status", "success").timer() != null);
        }
    }

    @Nested
    @DisplayName("Step-by-Step Failure & Compensation Verification")
    class StepFailureTests {

        @Test
        @DisplayName("2. Step 1 (VALIDATE) failure: transitions to COMPENSATED without invoking external ports")
        void testExecutePayment_Step1ValidationFailure() {
            Payment invalidPayment = new Payment(paymentId, "idem-101", sourceAccountId, destAccountId, -100L, "INR", "Invalid amount");

            Payment result = sagaOrchestrator.executePayment(invalidPayment);

            assertEquals(PaymentStatus.COMPENSATED, result.getStatus());
            assertTrue(result.getErrorMessage().contains("strictly positive"));

            verify(accountServicePort, never()).holdFunds(any(), any(), anyLong(), anyString());
            verify(accountServicePort, never()).debitAccount(any(), any(), anyLong(), anyString());
            verify(ledgerServicePort, never()).postTransaction(any(), any(), any(), anyLong(), anyString(), anyString());
            verify(accountServicePort, never()).releaseFunds(any(), any());
            verify(accountServicePort, never()).reverseDebit(any(), any());
            verify(ledgerServicePort, never()).reverseTransaction(any(), any());
        }

        @Test
        @DisplayName("3. Step 1 (VALIDATE) identical accounts failure: transitions to COMPENSATED")
        void testExecutePayment_Step1IdenticalAccountsFailure() {
            Payment sameAccountPayment = new Payment(paymentId, "idem-102", sourceAccountId, sourceAccountId, 5000L, "INR", "Same account");

            Payment result = sagaOrchestrator.executePayment(sameAccountPayment);

            assertEquals(PaymentStatus.COMPENSATED, result.getStatus());
            assertTrue(result.getErrorMessage().contains("identical"));

            verify(accountServicePort, never()).holdFunds(any(), any(), anyLong(), anyString());
        }

        @Test
        @DisplayName("4. Step 2 (HOLD) failure: triggers compensation without releasing hold (since hold never completed)")
        void testExecutePayment_Step2HoldFailure() {
            Payment payment = new Payment(paymentId, "idem-103", sourceAccountId, destAccountId, 5000L, "INR", "Hold fail");
            doThrow(PayFlowException.insufficientFunds("Insufficient balance"))
                    .when(accountServicePort).holdFunds(sourceAccountId, paymentId, 5000L, "INR");

            Payment result = sagaOrchestrator.executePayment(payment);

            assertEquals(PaymentStatus.COMPENSATED, result.getStatus());
            assertTrue(result.getErrorMessage().contains("Insufficient balance"));

            verify(accountServicePort).holdFunds(sourceAccountId, paymentId, 5000L, "INR");
            verify(accountServicePort, never()).debitAccount(any(), any(), anyLong(), anyString());
            verify(ledgerServicePort, never()).postTransaction(any(), any(), any(), anyLong(), anyString(), anyString());
            // HOLD step failed, so releaseFunds is NOT called
            verify(accountServicePort, never()).releaseFunds(any(), any());
        }

        @Test
        @DisplayName("5. Step 3 (DEBIT) failure: triggers compensation of Step 2 (releaseFunds)")
        void testExecutePayment_Step3DebitFailure_CompensatesHold() {
            Payment payment = new Payment(paymentId, "idem-104", sourceAccountId, destAccountId, 5000L, "INR", "Debit fail");
            doThrow(new RuntimeException("Account debit gateway connection timeout"))
                    .when(accountServicePort).debitAccount(sourceAccountId, paymentId, 5000L, "INR");

            Payment result = sagaOrchestrator.executePayment(payment);

            assertEquals(PaymentStatus.COMPENSATED, result.getStatus());

            // Forward calls
            verify(accountServicePort).holdFunds(sourceAccountId, paymentId, 5000L, "INR");
            verify(accountServicePort).debitAccount(sourceAccountId, paymentId, 5000L, "INR");
            verify(ledgerServicePort, never()).postTransaction(any(), any(), any(), anyLong(), anyString(), anyString());

            // Compensation call: Step 2 was completed, so releaseFunds must be called
            verify(accountServicePort).releaseFunds(sourceAccountId, paymentId);
            verify(accountServicePort, never()).reverseDebit(any(), any());
            verify(ledgerServicePort, never()).reverseTransaction(any(), any());
        }

        @Test
        @DisplayName("6. Step 4 (CREDIT) failure: ledger is never touched; reverseDebit then releaseFunds in reverse order")
        void testExecutePayment_Step4CreditFailure_CompensatesDebitAndHoldInReverse() {
            Payment payment = new Payment(paymentId, "idem-105", sourceAccountId, destAccountId, 5000L, "INR", "Credit fail");
            doThrow(new RuntimeException("Destination account unavailable"))
                    .when(accountServicePort).creditAccount(destAccountId, paymentId, 5000L, "INR");

            Payment result = sagaOrchestrator.executePayment(payment);

            assertEquals(PaymentStatus.COMPENSATED, result.getStatus());
            assertTrue(result.getErrorMessage().contains("Destination account unavailable"));

            verify(accountServicePort).debitAccount(sourceAccountId, paymentId, 5000L, "INR");
            verify(accountServicePort).creditAccount(destAccountId, paymentId, 5000L, "INR");
            verify(ledgerServicePort, never()).postTransaction(any(), any(), any(), anyLong(), anyString(), anyString());

            // The failed credit step is not compensated; only the steps that completed before it are
            InOrder compOrder = inOrder(accountServicePort);
            compOrder.verify(accountServicePort).reverseDebit(sourceAccountId, paymentId);
            compOrder.verify(accountServicePort).releaseFunds(sourceAccountId, paymentId);
            verify(accountServicePort, never()).reverseCredit(any(), any());
            verify(ledgerServicePort, never()).reverseTransaction(any(), any());

            verify(outboxWriter).insertEvent(eq("payment"), eq(paymentId.toString()), eq("payment.compensated"), any());
            verify(outboxWriter, never()).insertEvent(any(), any(), eq("payment.completed"), any());
        }

        @Test
        @DisplayName("6b. Step 5 (LEDGER) failure: the destination credit is reversed, then debit, then hold")
        void testExecutePayment_Step5LedgerFailure_ReversesCreditDebitAndHold() {
            Payment payment = new Payment(paymentId, "idem-105b", sourceAccountId, destAccountId, 5000L, "INR", "Ledger fail");
            doThrow(new RuntimeException("Ledger service unavailable"))
                    .when(ledgerServicePort).postTransaction(paymentId, sourceAccountId, destAccountId, 5000L, "INR", "idem-105b");

            Payment result = sagaOrchestrator.executePayment(payment);

            assertEquals(PaymentStatus.COMPENSATED, result.getStatus());

            verify(accountServicePort).creditAccount(destAccountId, paymentId, 5000L, "INR");
            verify(ledgerServicePort).postTransaction(paymentId, sourceAccountId, destAccountId, 5000L, "INR", "idem-105b");

            // Strict reverse order: 1. reverseCredit -> 2. reverseDebit -> 3. releaseFunds
            InOrder compOrder = inOrder(accountServicePort);
            compOrder.verify(accountServicePort).reverseCredit(destAccountId, paymentId);
            compOrder.verify(accountServicePort).reverseDebit(sourceAccountId, paymentId);
            compOrder.verify(accountServicePort).releaseFunds(sourceAccountId, paymentId);

            // The ledger post never succeeded, so there is nothing to reverse there
            verify(ledgerServicePort, never()).reverseTransaction(any(), any());
            verify(outboxWriter).insertEvent(eq("payment"), eq(paymentId.toString()), eq("payment.compensated"), any());
        }

        @Test
        @DisplayName("7. Explicit compensate() from order 6: reverses ledger -> credit -> debit -> hold in reverse order")
        void testCompensateFromOrder5() {
            Payment payment = new Payment(paymentId, "idem-106", sourceAccountId, destAccountId, 5000L, "INR", "Full compensation");
            payment.setStatus(PaymentStatus.FAILED);
            stateMachineFactory.build(payment);

            // Mark steps 1, 2, 3, 4, 5 as COMPLETED
            SagaStep s1 = new SagaStep(paymentId, StepName.VALIDATE, 1);
            s1.complete();
            SagaStep s2 = new SagaStep(paymentId, StepName.HOLD, 2);
            s2.complete();
            SagaStep s3 = new SagaStep(paymentId, StepName.DEBIT, 3);
            s3.complete();
            SagaStep s4 = new SagaStep(paymentId, StepName.CREDIT, 4);
            s4.complete();
            SagaStep s5 = new SagaStep(paymentId, StepName.LEDGER, 5);
            s5.complete();

            stepsStore.addAll(List.of(s1, s2, s3, s4, s5));

            Payment compensated = sagaOrchestrator.compensate(payment, 6);

            assertEquals(PaymentStatus.COMPENSATED, compensated.getStatus());

            // Verify 4-step reverse order: LEDGER (5) -> CREDIT (4) -> DEBIT (3) -> HOLD (2)
            InOrder compOrder = inOrder(ledgerServicePort, accountServicePort);
            compOrder.verify(ledgerServicePort).reverseTransaction(paymentId, "idem-106");
            compOrder.verify(accountServicePort).reverseCredit(destAccountId, paymentId);
            compOrder.verify(accountServicePort).reverseDebit(sourceAccountId, paymentId);
            compOrder.verify(accountServicePort).releaseFunds(sourceAccountId, paymentId);
        }
    }

    @Nested
    @DisplayName("Edge Cases, Recovery, and Resilience")
    class EdgeCasesAndRecoveryTests {

        @Test
        @DisplayName("8. Recovery / Idempotent Redelivery: skips already COMPLETED steps")
        void testExecutePayment_SkipsAlreadyCompletedSteps() {
            Payment payment = new Payment(paymentId, "idem-107", sourceAccountId, destAccountId, 5000L, "INR", "Recovery flow");
            payment.setStatus(PaymentStatus.DEBITING);

            // VALIDATE (1) and HOLD (2) already completed
            SagaStep step1 = new SagaStep(paymentId, StepName.VALIDATE, 1);
            step1.complete();
            SagaStep step2 = new SagaStep(paymentId, StepName.HOLD, 2);
            step2.complete();
            SagaStep step3 = new SagaStep(paymentId, StepName.DEBIT, 3);
            SagaStep step4 = new SagaStep(paymentId, StepName.CREDIT, 4);
            SagaStep step5 = new SagaStep(paymentId, StepName.LEDGER, 5);
            SagaStep step6 = new SagaStep(paymentId, StepName.CONFIRM, 6);

            stepsStore.addAll(List.of(step1, step2, step3, step4, step5, step6));

            Payment result = sagaOrchestrator.executePayment(payment);

            assertEquals(PaymentStatus.COMPLETED, result.getStatus());

            // Step 2 was already completed, so holdFunds must NOT be called again
            verify(accountServicePort, never()).holdFunds(any(), any(), anyLong(), anyString());
            // Steps 3, 4, 5 executed
            verify(accountServicePort).debitAccount(sourceAccountId, paymentId, 5000L, "INR");
            verify(accountServicePort).creditAccount(destAccountId, paymentId, 5000L, "INR");
            verify(ledgerServicePort).postTransaction(paymentId, sourceAccountId, destAccountId, 5000L, "INR", "idem-107");
        }

        @Test
        @DisplayName("9. Compensation continues remaining steps even if one compensation step fails")
        void testCompensate_ContinuesWhenSingleStepFails() {
            Payment payment = new Payment(paymentId, "idem-108", sourceAccountId, destAccountId, 5000L, "INR", "Error tolerance");
            payment.setStatus(PaymentStatus.FAILED);
            stateMachineFactory.build(payment);

            SagaStep s2 = new SagaStep(paymentId, StepName.HOLD, 2);
            s2.complete();
            SagaStep s3 = new SagaStep(paymentId, StepName.DEBIT, 3);
            s3.complete();
            SagaStep s4 = new SagaStep(paymentId, StepName.CREDIT, 4);
            s4.complete();
            SagaStep s5 = new SagaStep(paymentId, StepName.LEDGER, 5);
            s5.complete();

            stepsStore.addAll(List.of(s2, s3, s4, s5));

            // Make reverseTransaction throw
            doThrow(new RuntimeException("Ledger DB connection failure"))
                    .when(ledgerServicePort).reverseTransaction(paymentId, "idem-108");

            Payment result = sagaOrchestrator.compensate(payment, 6);

            assertEquals(PaymentStatus.COMPENSATED, result.getStatus());
            assertTrue(result.getErrorMessage().contains("CRITICAL: Incomplete compensation"));

            // Verify DLQ outbox event was published for failed step
            verify(outboxWriter).insertEvent(eq("payment"), eq(paymentId.toString()), eq("saga.compensation.failed"), any());

            // Even though reverseTransaction threw, reverseCredit, reverseDebit and releaseFunds were still executed
            verify(accountServicePort).reverseCredit(destAccountId, paymentId);
            verify(accountServicePort).reverseDebit(sourceAccountId, paymentId);
            verify(accountServicePort).releaseFunds(sourceAccountId, paymentId);
        }

        @Test
        @DisplayName("10. Compensation retries transient failure and succeeds on subsequent attempt")
        void testCompensate_RetriesTransientFailureAndSucceeds() {
            Payment payment = new Payment(paymentId, "idem-109", sourceAccountId, destAccountId, 5000L, "INR", "Retry test");
            payment.setStatus(PaymentStatus.FAILED);
            stateMachineFactory.build(payment);

            SagaStep s3 = new SagaStep(paymentId, StepName.DEBIT, 3);
            s3.complete();
            stepsStore.add(s3);

            // Fail on 1st attempt, succeed on 2nd attempt
            doThrow(new RuntimeException("Temporary network glitch"))
                    .doNothing()
                    .when(accountServicePort).reverseDebit(sourceAccountId, paymentId);

            Payment result = sagaOrchestrator.compensate(payment, 4);

            assertEquals(PaymentStatus.COMPENSATED, result.getStatus());
            assertEquals(StepStatus.COMPENSATED, s3.getStatus());
            // Outbox DLQ should NOT be emitted because retry succeeded
            verify(outboxWriter, never()).insertEvent(eq("payment"), anyString(), eq("saga.compensation.failed"), any());
        }

        @Test
        @DisplayName("11. executePayment throws NullPointerException when payment is null")
        void testExecutePaymentNullGuard() {
            assertThrows(NullPointerException.class, () -> sagaOrchestrator.executePayment(null));
        }
    }


    /**
     * Builds a real StateMachineFactory instance configuring the full Spring Statemachine transition graph.
     */
    private static PaymentStateMachineFactory createRealStateMachineFactory() {
        StateMachineFactory<PaymentStatus, PaymentEvent> factory = new StateMachineFactory<>() {
            @Override
            public StateMachine<PaymentStatus, PaymentEvent> getStateMachine() {
                return getStateMachine(UUID.randomUUID().toString());
            }

            @Override
            public StateMachine<PaymentStatus, PaymentEvent> getStateMachine(String machineId) {
                try {
                    StateMachineBuilder.Builder<PaymentStatus, PaymentEvent> builder = StateMachineBuilder.builder();
                    builder.configureConfiguration().withConfiguration().autoStartup(false);
                    builder.configureStates()
                            .withStates()
                            .initial(PaymentStatus.CREATED)
                            .states(EnumSet.allOf(PaymentStatus.class))
                            .end(PaymentStatus.COMPLETED)
                            .end(PaymentStatus.COMPENSATED);

                    builder.configureTransitions()
                            .withExternal().source(PaymentStatus.CREATED).target(PaymentStatus.VALIDATING).event(PaymentEvent.VALIDATE).and()
                            .withExternal().source(PaymentStatus.VALIDATING).target(PaymentStatus.HOLDING).event(PaymentEvent.PASS_VALIDATION).and()
                            .withExternal().source(PaymentStatus.HOLDING).target(PaymentStatus.DEBITING).event(PaymentEvent.HOLD_FUNDS).and()
                            .withExternal().source(PaymentStatus.DEBITING).target(PaymentStatus.CREDITING).event(PaymentEvent.DEBIT).and()
                            .withExternal().source(PaymentStatus.CREDITING).target(PaymentStatus.CONFIRMING).event(PaymentEvent.CREDIT).and()
                            .withExternal().source(PaymentStatus.CONFIRMING).target(PaymentStatus.COMPLETED).event(PaymentEvent.CONFIRM).and()
                            .withExternal().source(PaymentStatus.VALIDATING).target(PaymentStatus.FAILED).event(PaymentEvent.FAIL).and()
                            .withExternal().source(PaymentStatus.HOLDING).target(PaymentStatus.FAILED).event(PaymentEvent.FAIL).and()
                            .withExternal().source(PaymentStatus.DEBITING).target(PaymentStatus.FAILED).event(PaymentEvent.FAIL).and()
                            .withExternal().source(PaymentStatus.CREDITING).target(PaymentStatus.FAILED).event(PaymentEvent.FAIL).and()
                            .withExternal().source(PaymentStatus.CONFIRMING).target(PaymentStatus.FAILED).event(PaymentEvent.FAIL).and()
                            .withExternal().source(PaymentStatus.FAILED).target(PaymentStatus.COMPENSATING).event(PaymentEvent.START_COMPENSATION).and()
                            .withExternal().source(PaymentStatus.COMPENSATING).target(PaymentStatus.COMPENSATED).event(PaymentEvent.COMPENSATED);

                    return builder.build();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }

            @Override
            public StateMachine<PaymentStatus, PaymentEvent> getStateMachine(UUID uuid) {
                return getStateMachine(uuid.toString());
            }
        };
        return new PaymentStateMachineFactory(factory);
    }
}
