package com.payflow.account.adapter.out.persistence;

import com.payflow.account.domain.PaymentCredit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Spring Data JPA repository interface for PaymentCredit entities.
 */
@Repository
public interface SpringDataPaymentCreditRepository extends JpaRepository<PaymentCredit, UUID> {
}
