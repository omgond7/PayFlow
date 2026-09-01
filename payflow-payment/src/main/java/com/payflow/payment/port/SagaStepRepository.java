package com.payflow.payment.port;

import com.payflow.payment.domain.SagaStep;
import com.payflow.payment.domain.StepStatus;

import java.util.List;
import java.util.UUID;

/**
 * Port interface for managing Saga step persistence.
 */
public interface SagaStepRepository {

    /**
     * Persists initial saga steps for a payment.
     *
     * @param paymentId Payment UUID
     * @param steps     List of SagaStep entities
     */
    void createSteps(UUID paymentId, List<SagaStep> steps);

    /**
     * Updates the status of a specific saga step.
     *
     * @param stepId Step identifier
     * @param status New StepStatus
     */
    void updateStepStatus(long stepId, StepStatus status);

    /**
     * Retrieves all saga steps for a payment ordered by step_order.
     *
     * @param paymentId Payment UUID
     * @return List of SagaStep instances
     */
    List<SagaStep> findByPaymentId(UUID paymentId);

    /**
     * Saves or updates a saga step entity.
     *
     * @param step SagaStep entity
     * @return Saved SagaStep entity
     */
    SagaStep save(SagaStep step);
}
