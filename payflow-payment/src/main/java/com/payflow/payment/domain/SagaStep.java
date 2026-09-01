package com.payflow.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Domain entity representing a persistent step in a Payment Saga execution.
 */
@Entity
@Table(name = "saga_steps")
public class SagaStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "payment_id", nullable = false)
    private UUID paymentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "step_name", nullable = false, length = 50)
    private StepName stepName;

    @Column(name = "step_order", nullable = false)
    private int stepOrder;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private StepStatus status = StepStatus.PENDING;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version")
    private Integer version;

    public SagaStep() {
    }

    public SagaStep(UUID paymentId, StepName stepName, int stepOrder) {
        this.paymentId = paymentId;
        this.stepName = stepName;
        this.stepOrder = stepOrder;
        this.status = StepStatus.PENDING;
        this.createdAt = Instant.now();
    }

    public SagaStep(Long id, UUID paymentId, StepName stepName, int stepOrder, StepStatus status,
                    Instant startedAt, Instant completedAt, String errorMessage, Instant createdAt) {
        this(id, paymentId, stepName, stepOrder, status, startedAt, completedAt, errorMessage, createdAt, null);
    }

    public SagaStep(Long id, UUID paymentId, StepName stepName, int stepOrder, StepStatus status,
                    Instant startedAt, Instant completedAt, String errorMessage, Instant createdAt, Integer version) {
        this.id = id;
        this.paymentId = paymentId;
        this.stepName = stepName;
        this.stepOrder = stepOrder;
        this.status = status != null ? status : StepStatus.PENDING;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
        this.errorMessage = errorMessage;
        this.createdAt = createdAt != null ? createdAt : Instant.now();
        this.version = version;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.status == null) {
            this.status = StepStatus.PENDING;
        }
    }

    // Lifecycle helper methods
    public void start() {
        this.status = StepStatus.EXECUTING;
        this.startedAt = Instant.now();
    }

    public void complete() {
        this.status = StepStatus.COMPLETED;
        this.completedAt = Instant.now();
    }

    public void fail(String errorMessage) {
        this.status = StepStatus.FAILED;
        this.errorMessage = errorMessage;
        this.completedAt = Instant.now();
    }

    public void startCompensation() {
        this.status = StepStatus.COMPENSATING;
    }

    public void completeCompensation() {
        this.status = StepStatus.COMPENSATED;
        this.completedAt = Instant.now();
    }

    // Getters and Setters

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(UUID paymentId) {
        this.paymentId = paymentId;
    }

    public StepName getStepName() {
        return stepName;
    }

    public void setStepName(StepName stepName) {
        this.stepName = stepName;
    }

    public int getStepOrder() {
        return stepOrder;
    }

    public void setStepOrder(int stepOrder) {
        this.stepOrder = stepOrder;
    }

    public StepStatus getStatus() {
        return status;
    }

    public void setStatus(StepStatus status) {
        this.status = status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        SagaStep sagaStep = (SagaStep) o;
        return Objects.equals(id, sagaStep.id) &&
                Objects.equals(paymentId, sagaStep.paymentId) &&
                stepName == sagaStep.stepName &&
                stepOrder == sagaStep.stepOrder;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, paymentId, stepName, stepOrder);
    }

    @Override
    public String toString() {
        return "SagaStep{" +
                "id=" + id +
                ", paymentId=" + paymentId +
                ", stepName=" + stepName +
                ", stepOrder=" + stepOrder +
                ", status=" + status +
                ", startedAt=" + startedAt +
                ", completedAt=" + completedAt +
                '}';
    }
}
