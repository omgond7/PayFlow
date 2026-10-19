package com.payflow.payment.port;

import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;

import java.util.Optional;
import java.util.UUID;

/**
 * Port interface for Payment entity persistence operations.
 */
public interface PaymentRepository {

    /**
     * Persists or updates the Payment entity.
     *
     * @param payment Payment aggregate
     * @return persisted Payment
     */
    Payment save(Payment payment);

    /**
     * Finds a payment by its unique ID.
     *
     * @param id Payment UUID
     * @return Optional containing the payment if found
     */
    Optional<Payment> findById(UUID id);

    /**
     * Finds a payment by its idempotency key.
     *
     * @param key Idempotency key
     * @return Optional containing the payment if found
     */
    Optional<Payment> findByIdempotencyKey(String key);

    /**
     * Atomically transitions payment status using Compare-And-Swap (CAS) with optimistic concurrency version check.
     *
     * @param paymentId  Payment UUID
     * @param fromStatus Current expected status
     * @param toStatus   Target status
     * @param version    Current expected version
     * @return number of rows updated (1 if successful, 0 if CAS/version check failed)
     */
    int updateStatus(UUID paymentId, PaymentStatus fromStatus, PaymentStatus toStatus, int version);

    /**
     * Sets error message and updates payment timestamp.
     *
     * @param paymentId    Payment UUID
     * @param errorMessage Error message details
     */
    void setError(UUID paymentId, String errorMessage);

    /**
     * Finds in-flight or stalled payments updated before a given timestamp.
     *
     * @param statuses      Collection of candidate non-terminal PaymentStatus states
     * @param updatedBefore Timestamp threshold
     * @return List of matching Payment entities
     */
    java.util.List<Payment> findStuckPayments(java.util.Collection<PaymentStatus> statuses, java.time.Instant updatedBefore);

    /**
     * Atomically claims an exclusive recovery lease on a stalled payment using optimistic version fencing.
     * Increments version and refreshes updated_at timestamp.
     *
     * @param paymentId Current payment UUID
     * @param version   Expected entity version at read time
     * @param cutoff    Maximum updated_at timestamp cutoff
     * @return 1 if successfully leased, 0 if raced or modified by active saga owner
     */
    int claimForRecovery(UUID paymentId, int version, java.time.Instant cutoff);
}

