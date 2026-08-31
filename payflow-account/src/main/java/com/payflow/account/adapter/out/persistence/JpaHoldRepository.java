package com.payflow.account.adapter.out.persistence;

import com.payflow.account.domain.Hold;
import com.payflow.account.domain.HoldStatus;
import com.payflow.account.port.HoldRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence adapter implementing HoldRepository port via Spring Data JPA.
 */
@Repository
public class JpaHoldRepository implements HoldRepository {

    private final SpringDataHoldRepository repository;

    public JpaHoldRepository(SpringDataHoldRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public Hold save(Hold hold) {
        return repository.save(hold);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Hold> findById(UUID id) {
        return repository.findById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Hold> findByPaymentIdAndStatus(UUID paymentId, HoldStatus status) {
        return repository.findByPaymentIdAndStatus(paymentId, status);
    }

    @Override
    @Transactional(readOnly = true)
    public long sumActiveHolds(UUID accountId) {
        return repository.sumActiveHolds(accountId);
    }

    @Override
    @Transactional
    public int updateStatus(UUID id, HoldStatus fromStatus, HoldStatus toStatus) {
        return repository.updateStatus(id, fromStatus, toStatus);
    }
}
