package com.payflow.payment.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

public class SagaDefinitionTest {

    @Test
    @DisplayName("defaultDefinition() returns 5 steps ordered 1-5")
    void testDefaultDefinitionHasFiveStepsInOrder() {
        SagaDefinition sagaDef = SagaDefinition.defaultDefinition();
        List<SagaDefinition.SagaStepDef> steps = sagaDef.getSteps();

        assertNotNull(steps);
        assertEquals(5, steps.size(), "Default Saga definition must contain exactly 5 steps");

        // Verify order 1 to 5
        assertEquals(1, steps.get(0).order());
        assertEquals(StepName.VALIDATE, steps.get(0).name());

        assertEquals(2, steps.get(1).order());
        assertEquals(StepName.HOLD, steps.get(1).name());

        assertEquals(3, steps.get(2).order());
        assertEquals(StepName.DEBIT, steps.get(2).name());

        assertEquals(4, steps.get(3).order());
        assertEquals(StepName.CREDIT, steps.get(3).name());

        assertEquals(5, steps.get(4).order());
        assertEquals(StepName.CONFIRM, steps.get(4).name());
    }

    @Test
    @DisplayName("compensationOrder() returns Credit, Debit, Hold in reverse (3 steps, skipping Validate and Confirm)")
    void testCompensationOrderReturnsThreeStepsInReverse() {
        SagaDefinition sagaDef = SagaDefinition.defaultDefinition();
        List<SagaDefinition.SagaStepDef> compensationSteps = sagaDef.compensationOrder();

        assertNotNull(compensationSteps);
        assertEquals(3, compensationSteps.size(), "Compensation order must contain exactly 3 steps");

        // 1st compensating step: CREDIT (order 4)
        assertEquals(StepName.CREDIT, compensationSteps.get(0).name());
        assertEquals(4, compensationSteps.get(0).order());

        // 2nd compensating step: DEBIT (order 3)
        assertEquals(StepName.DEBIT, compensationSteps.get(1).name());
        assertEquals(3, compensationSteps.get(1).order());

        // 3rd compensating step: HOLD (order 2)
        assertEquals(StepName.HOLD, compensationSteps.get(2).name());
        assertEquals(2, compensationSteps.get(2).order());
    }

    @Test
    @DisplayName("Step 1 (Validate) and Step 5 (Confirm) have null compensation events")
    void testValidateAndConfirmHaveNullCompensationEvents() {
        SagaDefinition sagaDef = SagaDefinition.defaultDefinition();
        List<SagaDefinition.SagaStepDef> steps = sagaDef.getSteps();

        // Step 1: VALIDATE
        assertNull(steps.get(0).compensationEvent(), "VALIDATE step must have null compensation event");
        assertEquals(PaymentEvent.PASS_VALIDATION, steps.get(0).fsmEvent());

        // Step 2: HOLD
        assertNotNull(steps.get(1).compensationEvent(), "HOLD step must have compensation event");
        assertEquals(PaymentEvent.START_COMPENSATION, steps.get(1).compensationEvent());

        // Step 3: DEBIT
        assertNotNull(steps.get(2).compensationEvent(), "DEBIT step must have compensation event");
        assertEquals(PaymentEvent.START_COMPENSATION, steps.get(2).compensationEvent());

        // Step 4: CREDIT
        assertNotNull(steps.get(3).compensationEvent(), "CREDIT step must have compensation event");
        assertEquals(PaymentEvent.START_COMPENSATION, steps.get(3).compensationEvent());

        // Step 5: CONFIRM
        assertNull(steps.get(4).compensationEvent(), "CONFIRM step must have null compensation event");
        assertEquals(PaymentEvent.CONFIRM, steps.get(4).fsmEvent());
    }

    @Test
    @DisplayName("SagaStep JPA entity lifecycle methods and transitions")
    void testSagaStepEntityLifecycle() {
        UUID paymentId = UUID.randomUUID();
        SagaStep step = new SagaStep(paymentId, StepName.HOLD, 2);

        assertEquals(paymentId, step.getPaymentId());
        assertEquals(StepName.HOLD, step.getStepName());
        assertEquals(2, step.getStepOrder());
        assertEquals(StepStatus.PENDING, step.getStatus());
        assertNotNull(step.getCreatedAt());

        // Start step
        step.start();
        assertEquals(StepStatus.EXECUTING, step.getStatus());
        assertNotNull(step.getStartedAt());

        // Complete step
        step.complete();
        assertEquals(StepStatus.COMPLETED, step.getStatus());
        assertNotNull(step.getCompletedAt());

        // Compensation flow
        step.startCompensation();
        assertEquals(StepStatus.COMPENSATING, step.getStatus());

        step.completeCompensation();
        assertEquals(StepStatus.COMPENSATED, step.getStatus());

        // Test fail
        SagaStep failedStep = new SagaStep(paymentId, StepName.DEBIT, 3);
        failedStep.start();
        failedStep.fail("Insufficient funds");
        assertEquals(StepStatus.FAILED, failedStep.getStatus());
        assertEquals("Insufficient funds", failedStep.getErrorMessage());
        assertNotNull(failedStep.getCompletedAt());
    }
}
