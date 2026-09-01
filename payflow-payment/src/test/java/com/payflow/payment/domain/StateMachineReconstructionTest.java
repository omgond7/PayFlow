package com.payflow.payment.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.statemachine.StateMachine;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 57: State Machine Reconstruction Test Suite for PayFlow.
 *
 * Verifies that Spring Statemachine can be deterministically reconstructed from
 * every possible database state across all 10 PaymentStatus values:
 * 1. CREATED
 * 2. VALIDATING
 * 3. HOLDING
 * 4. DEBITING
 * 5. CREDITING
 * 6. CONFIRMING
 * 7. COMPLETED (Terminal)
 * 8. FAILED
 * 9. COMPENSATING
 * 10. COMPENSATED (Terminal)
 *
 * Proves that:
 * - All valid forward, failure, and compensation transitions are accepted.
 * - All invalid out-of-order events are strictly rejected without corrupting state.
 * - Both terminal states (COMPLETED and COMPENSATED) reject 100% of events.
 */
@SpringBootTest(classes = {PaymentStateMachineConfig.class, PaymentStateMachineFactory.class})
public class StateMachineReconstructionTest {

    @Autowired
    private PaymentStateMachineFactory stateMachineFactory;

    /**
     * Map of each status to its valid (Event -> TargetStatus) transitions.
     */
    private static final Map<PaymentStatus, Map<PaymentEvent, PaymentStatus>> VALID_TRANSITIONS = Map.of(
            PaymentStatus.CREATED, Map.of(
                    PaymentEvent.VALIDATE, PaymentStatus.VALIDATING
            ),
            PaymentStatus.VALIDATING, Map.of(
                    PaymentEvent.PASS_VALIDATION, PaymentStatus.HOLDING,
                    PaymentEvent.FAIL, PaymentStatus.FAILED
            ),
            PaymentStatus.HOLDING, Map.of(
                    PaymentEvent.HOLD_FUNDS, PaymentStatus.DEBITING,
                    PaymentEvent.FAIL, PaymentStatus.FAILED
            ),
            PaymentStatus.DEBITING, Map.of(
                    PaymentEvent.DEBIT, PaymentStatus.CREDITING,
                    PaymentEvent.FAIL, PaymentStatus.FAILED
            ),
            PaymentStatus.CREDITING, Map.of(
                    PaymentEvent.CREDIT, PaymentStatus.CONFIRMING,
                    PaymentEvent.FAIL, PaymentStatus.FAILED
            ),
            PaymentStatus.CONFIRMING, Map.of(
                    PaymentEvent.CONFIRM, PaymentStatus.COMPLETED,
                    PaymentEvent.FAIL, PaymentStatus.FAILED
            ),
            PaymentStatus.COMPLETED, Map.of(), // Terminal: no transitions
            PaymentStatus.FAILED, Map.of(
                    PaymentEvent.START_COMPENSATION, PaymentStatus.COMPENSATING
            ),
            PaymentStatus.COMPENSATING, Map.of(
                    PaymentEvent.COMPENSATED, PaymentStatus.COMPENSATED
            ),
            PaymentStatus.COMPENSATED, Map.of() // Terminal: no transitions
    );

    @Nested
    @DisplayName("1. State-by-State Individual Reconstruction Tests")
    class IndividualStateTests {

        @Test
        @DisplayName("State 1/10: CREATED — Accepts VALIDATE, rejects all other events")
        void testCreatedStateReconstruction() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("recon-created", PaymentStatus.CREATED);
            assertEquals(PaymentStatus.CREATED, sm.getState().getId());

            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.VALIDATE));
            assertEquals(PaymentStatus.VALIDATING, sm.getState().getId());
        }

        @Test
        @DisplayName("State 2/10: VALIDATING — Accepts PASS_VALIDATION and FAIL, rejects others")
        void testValidatingStateReconstruction() {
            // Path A: PASS_VALIDATION -> HOLDING
            StateMachine<PaymentStatus, PaymentEvent> smA = stateMachineFactory.build("recon-val-a", PaymentStatus.VALIDATING);
            assertTrue(stateMachineFactory.sendEvent(smA, PaymentEvent.PASS_VALIDATION));
            assertEquals(PaymentStatus.HOLDING, smA.getState().getId());

            // Path B: FAIL -> FAILED
            StateMachine<PaymentStatus, PaymentEvent> smB = stateMachineFactory.build("recon-val-b", PaymentStatus.VALIDATING);
            assertTrue(stateMachineFactory.sendEvent(smB, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.FAILED, smB.getState().getId());
        }

        @Test
        @DisplayName("State 3/10: HOLDING — Accepts HOLD_FUNDS and FAIL, rejects others")
        void testHoldingStateReconstruction() {
            // Path A: HOLD_FUNDS -> DEBITING
            StateMachine<PaymentStatus, PaymentEvent> smA = stateMachineFactory.build("recon-hold-a", PaymentStatus.HOLDING);
            assertTrue(stateMachineFactory.sendEvent(smA, PaymentEvent.HOLD_FUNDS));
            assertEquals(PaymentStatus.DEBITING, smA.getState().getId());

            // Path B: FAIL -> FAILED
            StateMachine<PaymentStatus, PaymentEvent> smB = stateMachineFactory.build("recon-hold-b", PaymentStatus.HOLDING);
            assertTrue(stateMachineFactory.sendEvent(smB, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.FAILED, smB.getState().getId());
        }

        @Test
        @DisplayName("State 4/10: DEBITING — Accepts DEBIT and FAIL, rejects others")
        void testDebitingStateReconstruction() {
            // Path A: DEBIT -> CREDITING
            StateMachine<PaymentStatus, PaymentEvent> smA = stateMachineFactory.build("recon-deb-a", PaymentStatus.DEBITING);
            assertTrue(stateMachineFactory.sendEvent(smA, PaymentEvent.DEBIT));
            assertEquals(PaymentStatus.CREDITING, smA.getState().getId());

            // Path B: FAIL -> FAILED
            StateMachine<PaymentStatus, PaymentEvent> smB = stateMachineFactory.build("recon-deb-b", PaymentStatus.DEBITING);
            assertTrue(stateMachineFactory.sendEvent(smB, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.FAILED, smB.getState().getId());
        }

        @Test
        @DisplayName("State 5/10: CREDITING — Accepts CREDIT and FAIL, rejects others")
        void testCreditingStateReconstruction() {
            // Path A: CREDIT -> CONFIRMING
            StateMachine<PaymentStatus, PaymentEvent> smA = stateMachineFactory.build("recon-cred-a", PaymentStatus.CREDITING);
            assertTrue(stateMachineFactory.sendEvent(smA, PaymentEvent.CREDIT));
            assertEquals(PaymentStatus.CONFIRMING, smA.getState().getId());

            // Path B: FAIL -> FAILED
            StateMachine<PaymentStatus, PaymentEvent> smB = stateMachineFactory.build("recon-cred-b", PaymentStatus.CREDITING);
            assertTrue(stateMachineFactory.sendEvent(smB, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.FAILED, smB.getState().getId());
        }

        @Test
        @DisplayName("State 6/10: CONFIRMING — Accepts CONFIRM and FAIL, rejects others")
        void testConfirmingStateReconstruction() {
            // Path A: CONFIRM -> COMPLETED
            StateMachine<PaymentStatus, PaymentEvent> smA = stateMachineFactory.build("recon-conf-a", PaymentStatus.CONFIRMING);
            assertTrue(stateMachineFactory.sendEvent(smA, PaymentEvent.CONFIRM));
            assertEquals(PaymentStatus.COMPLETED, smA.getState().getId());

            // Path B: FAIL -> FAILED
            StateMachine<PaymentStatus, PaymentEvent> smB = stateMachineFactory.build("recon-conf-b", PaymentStatus.CONFIRMING);
            assertTrue(stateMachineFactory.sendEvent(smB, PaymentEvent.FAIL));
            assertEquals(PaymentStatus.FAILED, smB.getState().getId());
        }

        @ParameterizedTest
        @EnumSource(PaymentEvent.class)
        @DisplayName("State 7/10: COMPLETED (Terminal) — Rejects all events")
        void testCompletedTerminalStateReconstruction(PaymentEvent event) {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("recon-term-completed-" + event, PaymentStatus.COMPLETED);
            assertEquals(PaymentStatus.COMPLETED, sm.getState().getId());

            boolean accepted = stateMachineFactory.sendEvent(sm, event);
            assertFalse(accepted, "Terminal state COMPLETED must reject event: " + event);
            assertEquals(PaymentStatus.COMPLETED, sm.getState().getId());
        }

        @Test
        @DisplayName("State 8/10: FAILED — Accepts START_COMPENSATION, rejects others")
        void testFailedStateReconstruction() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("recon-failed", PaymentStatus.FAILED);
            assertEquals(PaymentStatus.FAILED, sm.getState().getId());

            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.START_COMPENSATION));
            assertEquals(PaymentStatus.COMPENSATING, sm.getState().getId());
        }

        @Test
        @DisplayName("State 9/10: COMPENSATING — Accepts COMPENSATED, rejects others")
        void testCompensatingStateReconstruction() {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("recon-compensating", PaymentStatus.COMPENSATING);
            assertEquals(PaymentStatus.COMPENSATING, sm.getState().getId());

            assertTrue(stateMachineFactory.sendEvent(sm, PaymentEvent.COMPENSATED));
            assertEquals(PaymentStatus.COMPENSATED, sm.getState().getId());
        }

        @ParameterizedTest
        @EnumSource(PaymentEvent.class)
        @DisplayName("State 10/10: COMPENSATED (Terminal) — Rejects all events")
        void testCompensatedTerminalStateReconstruction(PaymentEvent event) {
            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build("recon-term-compensated-" + event, PaymentStatus.COMPENSATED);
            assertEquals(PaymentStatus.COMPENSATED, sm.getState().getId());

            boolean accepted = stateMachineFactory.sendEvent(sm, event);
            assertFalse(accepted, "Terminal state COMPENSATED must reject event: " + event);
            assertEquals(PaymentStatus.COMPENSATED, sm.getState().getId());
        }
    }

    @Nested
    @DisplayName("2. Exhaustive (10 Statuses x 9 Events = 90 Permutations) Matrix Invariant Test")
    class MatrixPermutationTests {

        @ParameterizedTest
        @EnumSource(PaymentStatus.class)
        @DisplayName("Exhaustively verify valid transitions and invalid rejections for every status")
        void testAllStatusesAgainstAllEvents(PaymentStatus initialStatus) {
            Map<PaymentEvent, PaymentStatus> validTransitionsForStatus = VALID_TRANSITIONS.getOrDefault(initialStatus, Map.of());

            for (PaymentEvent event : PaymentEvent.values()) {
                StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build(
                        "matrix-" + initialStatus + "-" + event,
                        initialStatus
                );

                assertNotNull(sm);
                assertEquals(initialStatus, sm.getState().getId());

                boolean accepted = stateMachineFactory.sendEvent(sm, event);

                if (validTransitionsForStatus.containsKey(event)) {
                    PaymentStatus expectedTarget = validTransitionsForStatus.get(event);
                    assertTrue(accepted, String.format(
                            "Status %s MUST accept valid event %s and transition to %s",
                            initialStatus, event, expectedTarget
                    ));
                    assertEquals(expectedTarget, sm.getState().getId());
                } else {
                    assertFalse(accepted, String.format(
                            "Status %s MUST reject invalid event %s and remain in %s",
                            initialStatus, event, initialStatus
                    ));
                    assertEquals(initialStatus, sm.getState().getId());
                }
            }
        }
    }

    @Nested
    @DisplayName("3. JPA Payment Entity Reconstruction & State Synchronization")
    class PaymentEntityReconstructionTests {

        @ParameterizedTest
        @EnumSource(PaymentStatus.class)
        @DisplayName("Reconstruct StateMachine from JPA Payment domain entity across all 10 states")
        void testReconstructionFromPaymentEntity(PaymentStatus status) {
            Payment payment = new Payment(
                    UUID.randomUUID(),
                    "recon-key-" + status.name().toLowerCase(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    10000L,
                    "INR",
                    "Reconstruction verification payment for status: " + status
            );
            payment.setStatus(status);

            StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.build(payment);

            assertNotNull(sm);
            assertEquals(status, sm.getState().getId());
            assertEquals(sm, payment.getStateMachine());
        }
    }
}
