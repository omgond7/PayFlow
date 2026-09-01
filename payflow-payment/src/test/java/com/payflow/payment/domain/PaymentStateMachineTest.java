package com.payflow.payment.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.statemachine.StateMachine;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(classes = {PaymentStateMachineConfig.class, PaymentStateMachineFactory.class})
public class PaymentStateMachineTest {

    @Autowired
    private PaymentStateMachineFactory stateMachineFactory;

    @Nested
    @DisplayName("Valid Transitions (Happy Path, Failures, and Compensations)")
    class ValidTransitions {

        @Test
        @DisplayName("1. Happy Path Sequence: CREATED -> VALIDATING -> HOLDING -> DEBITING -> CREDITING -> CONFIRMING -> COMPLETED")
        void testHappyPathAllTransitions() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("happy-path-all", PaymentStatus.CREATED);
            assertNotNull(sm);
            assertEquals(PaymentStatus.CREATED, sm.getState().getId());

            // 1. CREATED -> VALIDATING
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE));
            assertEquals(PaymentStatus.VALIDATING, sm.getState().getId());

            // 2. VALIDATING -> HOLDING
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.PASS_VALIDATION));
            assertEquals(PaymentStatus.HOLDING, sm.getState().getId());

            // 3. HOLDING -> DEBITING
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.HOLD_FUNDS));
            assertEquals(PaymentStatus.DEBITING, sm.getState().getId());

            // 4. DEBITING -> CREDITING
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.DEBIT));
            assertEquals(PaymentStatus.CREDITING, sm.getState().getId());

            // 5. CREDITING -> CONFIRMING
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.CREDIT));
            assertEquals(PaymentStatus.CONFIRMING, sm.getState().getId());

            // 6. CONFIRMING -> COMPLETED
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.CONFIRM));
            assertEquals(PaymentStatus.COMPLETED, sm.getState().getId());
        }

        @Test
        @DisplayName("2. Failure from VALIDATING -> FAILED on FAIL event")
        void testFailFromValidating() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("fail-val", PaymentStatus.VALIDATING);
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.FAILED, sm.getState().getId());
        }

        @Test
        @DisplayName("3. Failure from HOLDING -> FAILED on FAIL event")
        void testFailFromHolding() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("fail-hold", PaymentStatus.HOLDING);
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.FAILED, sm.getState().getId());
        }

        @Test
        @DisplayName("4. Failure from DEBITING -> FAILED on FAIL event")
        void testFailFromDebiting() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("fail-deb", PaymentStatus.DEBITING);
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.FAILED, sm.getState().getId());
        }

        @Test
        @DisplayName("5. Failure from CREDITING -> FAILED on FAIL event")
        void testFailFromCrediting() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("fail-cred", PaymentStatus.CREDITING);
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.FAILED, sm.getState().getId());
        }

        @Test
        @DisplayName("6. Failure from CONFIRMING -> FAILED on FAIL event")
        void testFailFromConfirming() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("fail-conf", PaymentStatus.CONFIRMING);
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.FAILED, sm.getState().getId());
        }

        @Test
        @DisplayName("7. Compensation Flow: FAILED -> COMPENSATING -> COMPENSATED")
        void testCompensationFlow() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("comp-flow", PaymentStatus.FAILED);
            assertEquals(PaymentStatus.FAILED, sm.getState().getId());

            // FAILED -> COMPENSATING
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.START_COMPENSATION));
            assertEquals(PaymentStatus.COMPENSATING, sm.getState().getId());

            // COMPENSATING -> COMPENSATED
            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.COMPENSATED));
            assertEquals(PaymentStatus.COMPENSATED, sm.getState().getId());
        }
    }

    @Nested
    @DisplayName("Invalid Transitions & Boundary Conditions")
    class InvalidTransitions {

        @ParameterizedTest
        @EnumSource(value = PaymentEvent.class, names = {"VALIDATE", "PASS_VALIDATION", "HOLD_FUNDS", "DEBIT", "CREDIT", "CONFIRM", "FAIL", "START_COMPENSATION", "COMPENSATED"})
        @DisplayName("8-16. Terminal State COMPLETED must reject all events")
        void testCompletedStateRejectsAllEvents(PaymentEvent event) {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("term-comp-" + event, PaymentStatus.COMPLETED);
            assertEquals(PaymentStatus.COMPLETED, sm.getState().getId());

            boolean accepted = stateMachineFactory.sendEvent(sm, event);
            assertFalse(accepted, "COMPLETED state must reject event: " + event);
            assertEquals(PaymentStatus.COMPLETED, sm.getState().getId());
        }

        @ParameterizedTest
        @EnumSource(value = PaymentEvent.class, names = {"VALIDATE", "PASS_VALIDATION", "HOLD_FUNDS", "DEBIT", "CREDIT", "CONFIRM", "FAIL", "START_COMPENSATION", "COMPENSATED"})
        @DisplayName("17-25. Terminal State COMPENSATED must reject all events")
        void testCompensatedStateRejectsAllEvents(PaymentEvent event) {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("term-comped-" + event, PaymentStatus.COMPENSATED);
            assertEquals(PaymentStatus.COMPENSATED, sm.getState().getId());

            boolean accepted = stateMachineFactory.sendEvent(sm, event);
            assertFalse(accepted, "COMPENSATED state must reject event: " + event);
            assertEquals(PaymentStatus.COMPENSATED, sm.getState().getId());
        }

        @Test
        @DisplayName("26. CREATED state rejects out-of-order events (HOLD_FUNDS, DEBIT, CONFIRM, FAIL)")
        void testCreatedStateRejectsOutOfOrderEvents() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("created-invalid", PaymentStatus.CREATED);

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.HOLD_FUNDS));
            assertEquals(PaymentStatus.CREATED, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.DEBIT));
            assertEquals(PaymentStatus.CREATED, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.CONFIRM));
            assertEquals(PaymentStatus.CREATED, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.CREATED, sm.getState().getId());
        }

        @Test
        @DisplayName("27. VALIDATING state rejects invalid events (VALIDATE, DEBIT, CONFIRM)")
        void testValidatingStateRejectsInvalidEvents() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("val-invalid", PaymentStatus.VALIDATING);

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE));
            assertEquals(PaymentStatus.VALIDATING, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.DEBIT));
            assertEquals(PaymentStatus.VALIDATING, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.CONFIRM));
            assertEquals(PaymentStatus.VALIDATING, sm.getState().getId());
        }

        @Test
        @DisplayName("28. HOLDING state rejects invalid events (VALIDATE, DEBIT, CONFIRM)")
        void testHoldingStateRejectsInvalidEvents() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("hold-invalid", PaymentStatus.HOLDING);

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE));
            assertEquals(PaymentStatus.HOLDING, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.DEBIT));
            assertEquals(PaymentStatus.HOLDING, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.CONFIRM));
            assertEquals(PaymentStatus.HOLDING, sm.getState().getId());
        }

        @Test
        @DisplayName("29. DEBITING state rejects invalid events (VALIDATE, PASS_VALIDATION, CONFIRM)")
        void testDebitingStateRejectsInvalidEvents() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("deb-invalid", PaymentStatus.DEBITING);

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE));
            assertEquals(PaymentStatus.DEBITING, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.PASS_VALIDATION));
            assertEquals(PaymentStatus.DEBITING, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.CONFIRM));
            assertEquals(PaymentStatus.DEBITING, sm.getState().getId());
        }

        @Test
        @DisplayName("30. CREDITING state rejects invalid events (VALIDATE, HOLD_FUNDS, DEBIT)")
        void testCreditingStateRejectsInvalidEvents() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("cred-invalid", PaymentStatus.CREDITING);

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE));
            assertEquals(PaymentStatus.CREDITING, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.HOLD_FUNDS));
            assertEquals(PaymentStatus.CREDITING, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.DEBIT));
            assertEquals(PaymentStatus.CREDITING, sm.getState().getId());
        }

        @Test
        @DisplayName("31. CONFIRMING state rejects invalid events (VALIDATE, DEBIT, CREDIT)")
        void testConfirmingStateRejectsInvalidEvents() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("conf-invalid", PaymentStatus.CONFIRMING);

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE));
            assertEquals(PaymentStatus.CONFIRMING, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.DEBIT));
            assertEquals(PaymentStatus.CONFIRMING, sm.getState().getId());

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.CREDIT));
            assertEquals(PaymentStatus.CONFIRMING, sm.getState().getId());
        }

        @Test
        @DisplayName("32. FAILED state rejects events other than START_COMPENSATION")
        void testFailedStateRejectsNonCompensationEvents() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("failed-invalid", PaymentStatus.FAILED);

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE));
            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.CONFIRM));
            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.DEBIT));
            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.COMPENSATED));
            assertEquals(PaymentStatus.FAILED, sm.getState().getId());
        }

        @Test
        @DisplayName("33. COMPENSATING state rejects events other than COMPENSATED")
        void testCompensatingStateRejectsNonCompensatedEvents() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("compensating-invalid", PaymentStatus.COMPENSATING);

            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE));
            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.CONFIRM));
            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.DEBIT));
            assertFalse(stateMachineFactory.sendEvent(sm, PaymentEvent.START_COMPENSATION));
            assertEquals(PaymentStatus.COMPENSATING, sm.getState().getId());
        }
    }

    @Nested
    @DisplayName("Payment Entity Reconstruction & Factory Integration")
    class EntityIntegration {

        @Test
        @DisplayName("34. Reconstruct state machine from database Payment entity and advance state")
        void testReconstructFromPaymentEntity() {
            Payment payment = new Payment(
                    UUID.randomUUID(),
                    "idem-key-123",
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    5000L,
                    "INR",
                    "Test transfer"
            );
            payment.setStatus(PaymentStatus.HOLDING);

            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build(payment);
            assertNotNull(sm);
            assertEquals(PaymentStatus.HOLDING, sm.getState().getId());
            assertEquals(sm, payment.getStateMachine());

            // Advance to DEBITING
            boolean accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.HOLD_FUNDS);
            assertTrue(accepted);
            assertEquals(PaymentStatus.DEBITING, sm.getState().getId());
        }

        @Test
        @DisplayName("35. Build state machine with null initial status defaults to CREATED")
        void testBuildWithNullStatusDefaultsToCreated() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("default-status-test", null);
            assertNotNull(sm);
            assertEquals(PaymentStatus.CREATED, sm.getState().getId());
        }
    }
}
