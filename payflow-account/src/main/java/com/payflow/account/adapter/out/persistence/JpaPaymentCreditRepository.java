package com.payflow.account.adapter.out.persistence;

import com.payflow.account.domain.PaymentCredit;
import com.payflow.account.port.PaymentCreditRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence adapter implementing PaymentCreditRepository via Spring Data JPA.
 */
@Repository
public class JpaPaymentCreditRepository implements PaymentCreditRepository {

    private final SpringDataPaymentCreditRepository repository;

    public JpaPaymentCreditRepository(SpringDataPaymentCreditRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public PaymentCredit save(PaymentCredit credit) {
        return repository.save(credit);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PaymentCredit> findByPaymentId(UUID paymentId) {
        return repository.findById(paymentId);
    }
}
