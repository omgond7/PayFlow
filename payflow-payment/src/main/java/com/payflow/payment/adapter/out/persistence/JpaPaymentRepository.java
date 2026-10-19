package com.payflow.payment.adapter.out.persistence;

import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.port.PaymentRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence adapter implementing PaymentRepository port via Spring Data JPA.
 */
@Repository
public class JpaPaymentRepository implements PaymentRepository {

    private final SpringDataPaymentRepository repository;

    public JpaPaymentRepository(SpringDataPaymentRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public Payment save(Payment payment) {
        return repository.save(payment);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Payment> findById(UUID id) {
        return repository.findById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Payment> findByIdempotencyKey(String key) {
        return repository.findByIdempotencyKey(key);
    }

    @Override
    @Transactional
    public int updateStatus(UUID paymentId, PaymentStatus fromStatus, PaymentStatus toStatus, int version) {
        return repository.updateStatus(paymentId, fromStatus, toStatus, version);
    }

    @Override
    @Transactional
    public void setError(UUID paymentId, String errorMessage) {
        repository.setError(paymentId, errorMessage);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<Payment> findStuckPayments(java.util.Collection<PaymentStatus> statuses, java.time.Instant updatedBefore) {
        return repository.findByStatusInAndUpdatedAtBefore(statuses, updatedBefore);
    }

    @Override
    @Transactional
    public int claimForRecovery(UUID paymentId, int version, java.time.Instant cutoff) {
        return repository.claimForRecovery(paymentId, version, cutoff);
    }
}

