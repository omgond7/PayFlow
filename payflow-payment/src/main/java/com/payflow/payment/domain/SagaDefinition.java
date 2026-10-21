package com.payflow.payment.domain;

import java.util.List;

/**
 * Defines the sequence of forward and compensating steps for Payment Saga executions.
 */
public class SagaDefinition {

    /**
     * Definition of a single step within a Saga.
     */
    public record SagaStepDef(
            StepName name,
            int order,
            PaymentEvent fsmEvent,
            PaymentEvent compensationEvent
    ) {}

    private final List<SagaStepDef> steps;

    public SagaDefinition(List<SagaStepDef> steps) {
        this.steps = List.copyOf(steps);
    }

    /**
     * Creates the canonical default payment saga definition with 6 forward steps ordered 1 to 6.
     *
     * <p>The state machine has a single {@code CREDITING} state that spans both the destination credit
     * and the ledger post, so only the {@code LEDGER} step, the last one in that state, fires
     * {@link PaymentEvent#CREDIT}.
     */
    public static SagaDefinition defaultDefinition() {
        return new SagaDefinition(List.of(
                new SagaStepDef(StepName.VALIDATE, 1, PaymentEvent.PASS_VALIDATION, null),
                new SagaStepDef(StepName.HOLD, 2, PaymentEvent.HOLD_FUNDS, PaymentEvent.START_COMPENSATION),
                new SagaStepDef(StepName.DEBIT, 3, PaymentEvent.DEBIT, PaymentEvent.START_COMPENSATION),
                new SagaStepDef(StepName.CREDIT, 4, null, PaymentEvent.START_COMPENSATION),
                new SagaStepDef(StepName.LEDGER, 5, PaymentEvent.CREDIT, PaymentEvent.START_COMPENSATION),
                new SagaStepDef(StepName.CONFIRM, 6, PaymentEvent.CONFIRM, null)
        ));
    }

    /**
     * Returns the order of the last forward step. Compensating from this order means every step
     * before it is eligible to be undone.
     */
    public int lastStepOrder() {
        return steps.stream().mapToInt(SagaStepDef::order).max().orElse(0);
    }

    /**
     * Returns the full list of forward steps.
     */
    public List<SagaStepDef> getSteps() {
        return steps;
    }

    /**
     * Returns the compensating steps in reverse execution order (Ledger -> Credit -> Debit -> Hold),
     * filtering out non-compensable steps (Validate, Confirm).
     */
    public List<SagaStepDef> compensationOrder() {
        return steps.stream()
                .filter(step -> step.compensationEvent() != null)
                .sorted((stepA, stepB) -> Integer.compare(stepB.order(), stepA.order()))
                .toList();
    }
}
