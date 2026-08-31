package com.payflow.payment.adapter.out.persistence;

import com.payflow.payment.domain.SagaStep;
import com.payflow.payment.domain.StepStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository interface for SagaStep entities.
 */
@Repository
public interface SpringDataSagaStepRepository extends JpaRepository<SagaStep, Long> {

    List<SagaStep> findByPaymentIdOrderByStepOrderAsc(UUID paymentId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE SagaStep s SET s.status = :status WHERE s.id = :stepId")
    void updateStepStatus(@Param("stepId") long stepId, @Param("status") StepStatus status);
}
