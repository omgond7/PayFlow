package com.payflow.ledger.adapter.out.persistence;

import com.payflow.ledger.domain.LedgerTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for immutable LedgerTransaction entities.
 * STRICTLY APPEND-ONLY: NO UPDATE OR DELETE OPERATIONS PERMITTED.
 */
@Repository
public interface SpringDataLedgerTransactionRepository extends JpaRepository<LedgerTransaction, UUID> {

    Optional<LedgerTransaction> findByIdempotencyKey(String idempotencyKey);
}
