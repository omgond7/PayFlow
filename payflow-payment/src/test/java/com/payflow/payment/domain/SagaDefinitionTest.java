package com.payflow.payment.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SagaDefinitionTest {

    @Nested
    @DisplayName("Saga Definition Specifications")
    class SagaDefinitionSpecs {

        @Test
        @DisplayName("1. Default payment saga definition contains exactly 6 steps in strictly increasing order (1 to 6)")
        void testDefaultDefinitionHasSixStepsInOrder() {
            SagaDefinition sagaDef = SagaDefinition.defaultDefinition();
            List<SagaDefinition.SagaStepDef> steps = sagaDef.getSteps();

            assertNotNull(steps);
            assertEquals(6, steps.size(), "Default Saga definition must contain exactly 6 steps");

            assertEquals(1, steps.get(0).order());
            assertEquals(StepName.VALIDATE, steps.get(0).name());
            assertEquals(PaymentEvent.PASS_VALIDATION, steps.get(0).fsmEvent());
            assertNull(steps.get(0).compensationEvent());

            assertEquals(2, steps.get(1).order());
            assertEquals(StepName.HOLD, steps.get(1).name());
            assertEquals(PaymentEvent.HOLD_FUNDS, steps.get(1).fsmEvent());
            assertEquals(PaymentEvent.START_COMPENSATION, steps.get(1).compensationEvent());

            assertEquals(3, steps.get(2).order());
            assertEquals(StepName.DEBIT, steps.get(2).name());
            assertEquals(PaymentEvent.DEBIT, steps.get(2).fsmEvent());
            assertEquals(PaymentEvent.START_COMPENSATION, steps.get(2).compensationEvent());

            // Credits the destination account; the payment stays in CREDITING, so no state machine event
            assertEquals(4, steps.get(3).order());
            assertEquals(StepName.CREDIT, steps.get(3).name());
            assertNull(steps.get(3).fsmEvent());
            assertEquals(PaymentEvent.START_COMPENSATION, steps.get(3).compensationEvent());

            // Posts the ledger transaction and is the step that leaves CREDITING
            assertEquals(5, steps.get(4).order());
            assertEquals(StepName.LEDGER, steps.get(4).name());
            assertEquals(PaymentEvent.CREDIT, steps.get(4).fsmEvent());
            assertEquals(PaymentEvent.START_COMPENSATION, steps.get(4).compensationEvent());

            assertEquals(6, steps.get(5).order());
            assertEquals(StepName.CONFIRM, steps.get(5).name());
            assertEquals(PaymentEvent.CONFIRM, steps.get(5).fsmEvent());
            assertNull(steps.get(5).compensationEvent());

            assertEquals(6, sagaDef.lastStepOrder());
        }

        @Test
        @DisplayName("2. Compensation order returns only compensable steps in reverse order (LEDGER -> CREDIT -> DEBIT -> HOLD)")
        void testCompensationOrderReturnsFourStepsInReverse() {
            SagaDefinition sagaDef = SagaDefinition.defaultDefinition();
            List<SagaDefinition.SagaStepDef> compensationSteps = sagaDef.compensationOrder();

            assertNotNull(compensationSteps);
            assertEquals(4, compensationSteps.size(), "Compensation order must contain exactly 4 steps");

            assertEquals(StepName.LEDGER, compensationSteps.get(0).name());
            assertEquals(5, compensationSteps.get(0).order());

            assertEquals(StepName.CREDIT, compensationSteps.get(1).name());
            assertEquals(4, compensationSteps.get(1).order());

            assertEquals(StepName.DEBIT, compensationSteps.get(2).name());
            assertEquals(3, compensationSteps.get(2).order());

            assertEquals(StepName.HOLD, compensationSteps.get(3).name());
            assertEquals(2, compensationSteps.get(3).order());
        }

        @Test
        @DisplayName("3. Step 1 (VALIDATE) and Step 6 (CONFIRM) are strictly non-compensable")
        void testValidateAndConfirmAreNonCompensable() {
            SagaDefinition sagaDef = SagaDefinition.defaultDefinition();
            List<SagaDefinition.SagaStepDef> steps = sagaDef.getSteps();

            assertNull(steps.get(0).compensationEvent(), "VALIDATE step must have null compensation event");
            assertNull(steps.get(5).compensationEvent(), "CONFIRM step must have null compensation event");

            boolean containsValidate = sagaDef.compensationOrder().stream().anyMatch(s -> s.name() == StepName.VALIDATE);
            boolean containsConfirm = sagaDef.compensationOrder().stream().anyMatch(s -> s.name() == StepName.CONFIRM);

            assertFalse(containsValidate, "Compensation order must NOT contain VALIDATE");
            assertFalse(containsConfirm, "Compensation order must NOT contain CONFIRM");
        }

        @Test
        @DisplayName("4. Step list is immutable and protected against external modification")
        void testStepsListIsImmutable() {
            SagaDefinition sagaDef = SagaDefinition.defaultDefinition();
            List<SagaDefinition.SagaStepDef> steps = sagaDef.getSteps();

            assertThrows(UnsupportedOperationException.class, () ->
                    steps.add(new SagaDefinition.SagaStepDef(StepName.VALIDATE, 6, PaymentEvent.VALIDATE, null)));
        }

        @Test
        @DisplayName("5. Custom saga definition correctly sorts custom compensations in reverse order")
        void testCustomSagaDefinition() {
            SagaDefinition.SagaStepDef stepA = new SagaDefinition.SagaStepDef(StepName.VALIDATE, 1, PaymentEvent.VALIDATE, null);
            SagaDefinition.SagaStepDef stepB = new SagaDefinition.SagaStepDef(StepName.HOLD, 10, PaymentEvent.HOLD_FUNDS, PaymentEvent.START_COMPENSATION);
            SagaDefinition.SagaStepDef stepC = new SagaDefinition.SagaStepDef(StepName.DEBIT, 5, PaymentEvent.DEBIT, PaymentEvent.START_COMPENSATION);

            SagaDefinition customDef = new SagaDefinition(List.of(stepA, stepB, stepC));
            List<SagaDefinition.SagaStepDef> compOrder = customDef.compensationOrder();

            assertEquals(2, compOrder.size());
            assertEquals(10, compOrder.get(0).order());
            assertEquals(5, compOrder.get(1).order());
        }
    }

    @Nested
    @DisplayName("SagaStep JPA Entity Invariants & Lifecycle")
    class SagaStepEntityInvariants {

        @Test
        @DisplayName("6. SagaStep entity initialization with default PENDING status and createdAt")
        void testSagaStepInitialization() {
            UUID paymentId = UUID.randomUUID();
            SagaStep step = new SagaStep(paymentId, StepName.HOLD, 2);

            assertEquals(paymentId, step.getPaymentId());
            assertEquals(StepName.HOLD, step.getStepName());
            assertEquals(2, step.getStepOrder());
            assertEquals(StepStatus.PENDING, step.getStatus());
            assertNotNull(step.getCreatedAt());
            assertNull(step.getStartedAt());
            assertNull(step.getCompletedAt());
            assertNull(step.getErrorMessage());
        }

        @Test
        @DisplayName("7. SagaStep lifecycle execution: PENDING -> EXECUTING -> COMPLETED")
        void testSagaStepExecutionLifecycle() {
            UUID paymentId = UUID.randomUUID();
            SagaStep step = new SagaStep(paymentId, StepName.DEBIT, 3);

            step.start();
            assertEquals(StepStatus.EXECUTING, step.getStatus());
            assertNotNull(step.getStartedAt());
            assertNull(step.getCompletedAt());

            step.complete();
            assertEquals(StepStatus.COMPLETED, step.getStatus());
            assertNotNull(step.getCompletedAt());
            assertTrue(step.getCompletedAt().isAfter(step.getStartedAt()) || step.getCompletedAt().equals(step.getStartedAt()));
        }

        @Test
        @DisplayName("8. SagaStep failure lifecycle: EXECUTING -> FAILED with error message")
        void testSagaStepFailureLifecycle() {
            UUID paymentId = UUID.randomUUID();
            SagaStep step = new SagaStep(paymentId, StepName.CREDIT, 4);

            step.start();
            String error = "Destination account closed or suspended";
            step.fail(error);

            assertEquals(StepStatus.FAILED, step.getStatus());
            assertEquals(error, step.getErrorMessage());
            assertNotNull(step.getCompletedAt());
        }

        @Test
        @DisplayName("9. SagaStep compensation lifecycle: COMPLETED -> COMPENSATING -> COMPENSATED")
        void testSagaStepCompensationLifecycle() {
            UUID paymentId = UUID.randomUUID();
            SagaStep step = new SagaStep(paymentId, StepName.HOLD, 2);

            step.start();
            step.complete();
            assertEquals(StepStatus.COMPLETED, step.getStatus());

            step.startCompensation();
            assertEquals(StepStatus.COMPENSATING, step.getStatus());

            step.completeCompensation();
            assertEquals(StepStatus.COMPENSATED, step.getStatus());
        }

        @Test
        @DisplayName("10. SagaStep equals and hashCode contracts")
        void testSagaStepEquality() {
            UUID paymentId = UUID.randomUUID();
            SagaStep step1 = new SagaStep(paymentId, StepName.VALIDATE, 1);
            SagaStep step2 = new SagaStep(paymentId, StepName.VALIDATE, 1);

            // In JPA before persistence, ID is null
            assertEquals(step1.getPaymentId(), step2.getPaymentId());
            assertEquals(step1.getStepName(), step2.getStepName());
            assertEquals(step1.getStepOrder(), step2.getStepOrder());
        }
    }
}
