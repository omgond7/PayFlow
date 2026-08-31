package com.payflow.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;
import org.springframework.statemachine.StateMachine;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Payment domain entity representing a distributed payment workflow.
 */
@Entity
@Table(name = "payments")
public class Payment implements Persistable<UUID> {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 255)
    private String idempotencyKey;

    @Column(name = "source_account_id", nullable = false, updatable = false)
    private UUID sourceAccountId;

    @Column(name = "dest_account_id", nullable = false, updatable = false)
    private UUID destAccountId;

    @Column(name = "amount", nullable = false, updatable = false)
    private long amount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private PaymentStatus status = PaymentStatus.CREATED;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata")
    private String metadata;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version = 1;

    @Transient
    private boolean isNew = true;

    @Transient
    private StateMachine<PaymentStatus, PaymentEvent> stateMachine;

    public Payment() {
    }

    public Payment(UUID id, String idempotencyKey, UUID sourceAccountId, UUID destAccountId,
                   long amount, String currency, String description) {
        this.id = id != null ? id : UUID.randomUUID();
        this.idempotencyKey = idempotencyKey;
        this.sourceAccountId = sourceAccountId;
        this.destAccountId = destAccountId;
        this.amount = amount;
        this.currency = currency != null ? currency : "INR";
        this.status = PaymentStatus.CREATED;
        this.description = description;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
        this.version = 1;
        this.isNew = true;
    }

    @Override
    public boolean isNew() {
        return this.isNew;
    }

    @PostPersist
    @PostLoad
    protected void markNotNew() {
        this.isNew = false;
    }

    @PrePersist
    protected void onCreate() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.updatedAt == null) {
            this.updatedAt = Instant.now();
        }
        if (this.status == null) {
            this.status = PaymentStatus.CREATED;
        }
        if (this.currency == null) {
            this.currency = "INR";
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public void setStateMachine(StateMachine<PaymentStatus, PaymentEvent> stateMachine) {
        this.stateMachine = stateMachine;
    }

    public void bindStateMachine(StateMachine<PaymentStatus, PaymentEvent> stateMachine) {
        this.stateMachine = stateMachine;
    }

    public StateMachine<PaymentStatus, PaymentEvent> getStateMachine() {
        return stateMachine;
    }

    public boolean sendEvent(PaymentEvent event) {
        if (stateMachine == null) {
            throw new IllegalStateException("StateMachine is not bound to this payment entity");
        }
        org.springframework.messaging.Message<PaymentEvent> message =
                org.springframework.messaging.support.MessageBuilder
                        .withPayload(event)
                        .setHeader("paymentId", this.id)
                        .build();
        org.springframework.statemachine.StateMachineEventResult<PaymentStatus, PaymentEvent> result =
                stateMachine.sendEvent(reactor.core.publisher.Mono.just(message)).blockLast();
        boolean accepted = result != null && result.getResultType() == org.springframework.statemachine.StateMachineEventResult.ResultType.ACCEPTED;
        if (accepted) {
            this.status = stateMachine.getState().getId();
            this.updatedAt = Instant.now();
            if (this.status == PaymentStatus.COMPLETED || this.status == PaymentStatus.FAILED || this.status == PaymentStatus.COMPENSATED) {
                this.completedAt = Instant.now();
            }
        }
        return accepted;
    }

    // Getters and Setters

    @Override
    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public UUID getSourceAccountId() {
        return sourceAccountId;
    }

    public void setSourceAccountId(UUID sourceAccountId) {
        this.sourceAccountId = sourceAccountId;
    }

    public UUID getDestAccountId() {
        return destAccountId;
    }

    public void setDestAccountId(UUID destAccountId) {
        this.destAccountId = destAccountId;
    }

    public long getAmount() {
        return amount;
    }

    public void setAmount(long amount) {
        this.amount = amount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public void setStatus(PaymentStatus status) {
        this.status = status;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getMetadata() {
        return metadata;
    }

    public void setMetadata(String metadata) {
        this.metadata = metadata;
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

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Payment payment = (Payment) o;
        return Objects.equals(id, payment.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "Payment{" +
                "id=" + id +
                ", idempotencyKey='" + idempotencyKey + '\'' +
                ", sourceAccountId=" + sourceAccountId +
                ", destAccountId=" + destAccountId +
                ", amount=" + amount +
                ", currency='" + currency + '\'' +
                ", status=" + status +
                ", version=" + version +
                '}';
    }
}
