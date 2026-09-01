package com.payflow.payment.adapter.out.persistence;

import com.payflow.payment.domain.SagaStep;
import com.payflow.payment.domain.StepStatus;
import com.payflow.payment.port.SagaStepRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Persistence adapter implementing SagaStepRepository port via Spring Data JPA.
 */
@Repository
public class JpaSagaStepRepository implements SagaStepRepository {

    private final SpringDataSagaStepRepository repository;

    public JpaSagaStepRepository(SpringDataSagaStepRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void createSteps(UUID paymentId, List<SagaStep> steps) {
        if (steps != null && !steps.isEmpty()) {
            for (SagaStep step : steps) {
                step.setPaymentId(paymentId);
            }
            repository.saveAll(steps);
        }
    }

    @Override
    @Transactional
    public void updateStepStatus(long stepId, StepStatus status) {
        repository.updateStepStatus(stepId, status);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SagaStep> findByPaymentId(UUID paymentId) {
        return repository.findByPaymentIdOrderByStepOrderAsc(paymentId);
    }

    @Override
    @Transactional
    public SagaStep save(SagaStep step) {
        return repository.save(step);
    }
}
