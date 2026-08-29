package com.payflow.payment.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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

    @Test
    @DisplayName("Happy path: CREATED -> VALIDATING -> HOLDING -> DEBITING -> CREDITING -> CONFIRMING -> COMPLETED (6 transitions)")
    void testHappyPathAllTransitions() {
        StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("happy-path-test", PaymentStatus.CREATED);
        assertNotNull(sm);
        assertEquals(PaymentStatus.CREATED, sm.getState().getId());

        // 1. CREATED -> VALIDATING
        boolean accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE);
        assertTrue(accepted, "Event VALIDATE should be accepted");
        assertEquals(PaymentStatus.VALIDATING, sm.getState().getId());

        // 2. VALIDATING -> HOLDING
        accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.PASS_VALIDATION);
        assertTrue(accepted, "Event PASS_VALIDATION should be accepted");
        assertEquals(PaymentStatus.HOLDING, sm.getState().getId());

        // 3. HOLDING -> DEBITING
        accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.HOLD_FUNDS);
        assertTrue(accepted, "Event HOLD_FUNDS should be accepted");
        assertEquals(PaymentStatus.DEBITING, sm.getState().getId());

        // 4. DEBITING -> CREDITING
        accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.DEBIT);
        assertTrue(accepted, "Event DEBIT should be accepted");
        assertEquals(PaymentStatus.CREDITING, sm.getState().getId());

        // 5. CREDITING -> CONFIRMING
        accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.CREDIT);
        assertTrue(accepted, "Event CREDIT should be accepted");
        assertEquals(PaymentStatus.CONFIRMING, sm.getState().getId());

        // 6. CONFIRMING -> COMPLETED
        accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.CONFIRM);
        assertTrue(accepted, "Event CONFIRM should be accepted");
        assertEquals(PaymentStatus.COMPLETED, sm.getState().getId());
    }

    @Test
    @DisplayName("Failure path: DEBITING -> FAILED on FAIL event")
    void testFailFromDebiting() {
        StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("fail-debiting-test", PaymentStatus.DEBITING);
        assertEquals(PaymentStatus.DEBITING, sm.getState().getId());

        boolean accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.FAIL);
        assertTrue(accepted, "Event FAIL should be accepted from DEBITING");
        assertEquals(PaymentStatus.FAILED, sm.getState().getId());
    }

    @Test
    @DisplayName("Invalid transition: COMPLETED -> VALIDATE must be rejected")
    void testInvalidTransitionFromCompleted() {
        StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("invalid-transition-test", PaymentStatus.COMPLETED);
        assertEquals(PaymentStatus.COMPLETED, sm.getState().getId());

        boolean accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE);
        assertFalse(accepted, "Event VALIDATE must be rejected from COMPLETED");
        assertEquals(PaymentStatus.COMPLETED, sm.getState().getId(), "State must remain COMPLETED");
    }

    @Test
    @DisplayName("Compensation flow: FAILED -> COMPENSATING -> COMPENSATED")
    void testCompensationFlow() {
        StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("compensation-test", PaymentStatus.FAILED);
        assertEquals(PaymentStatus.FAILED, sm.getState().getId());

        // 1. FAILED -> COMPENSATING
        boolean accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.START_COMPENSATION);
        assertTrue(accepted, "Event START_COMPENSATION should be accepted from FAILED");
        assertEquals(PaymentStatus.COMPENSATING, sm.getState().getId());

        // 2. COMPENSATING -> COMPENSATED
        accepted = stateMachineFactory.sendEvent(sm, PaymentEvent.COMPENSATED);
        assertTrue(accepted, "Event COMPENSATED should be accepted from COMPENSATING");
        assertEquals(PaymentStatus.COMPENSATED, sm.getState().getId());
    }

    @Test
    @DisplayName("Reconstruct state machine from database Payment entity")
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
}
