package com.payflow.ledger.adapter.out.persistence;

import com.payflow.ledger.domain.LedgerEntry;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for immutable LedgerEntry entities.
 * STRICTLY APPEND-ONLY: NO UPDATE OR DELETE OPERATIONS PERMITTED.
 */
@Repository
public interface SpringDataLedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    @Query("SELECT le FROM LedgerEntry le WHERE le.accountId = :accountId ORDER BY le.createdAt DESC, le.id DESC")
    List<LedgerEntry> findByAccountIdOrderByCreatedAtDesc(@Param("accountId") UUID accountId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT le FROM LedgerEntry le WHERE le.accountId = :accountId ORDER BY le.createdAt DESC, le.id DESC")
    List<LedgerEntry> findLatestForUpdate(@Param("accountId") UUID accountId, Pageable pageable);

    @Query("SELECT le.balanceAfter FROM LedgerEntry le " +
            "WHERE le.accountId = :accountId AND le.createdAt <= :at " +
            "ORDER BY le.createdAt DESC, le.id DESC")
    List<Long> findBalanceAtTime(@Param("accountId") UUID accountId, @Param("at") Instant at, Pageable pageable);

    List<LedgerEntry> findByTransactionId(UUID transactionId);
}

