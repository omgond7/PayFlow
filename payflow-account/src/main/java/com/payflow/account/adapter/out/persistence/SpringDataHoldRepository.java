package com.payflow.account.adapter.out.persistence;

import com.payflow.account.domain.Hold;
import com.payflow.account.domain.HoldStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository interface for Hold entities.
 */
@Repository
public interface SpringDataHoldRepository extends JpaRepository<Hold, UUID> {

    Optional<Hold> findByPaymentIdAndStatus(UUID paymentId, HoldStatus status);

    @Query("SELECT COALESCE(SUM(h.amount), 0) FROM Hold h " +
            "WHERE h.accountId = :accountId AND h.status = 'ACTIVE' AND h.expiresAt > CURRENT_INSTANT")
    long sumActiveHolds(@Param("accountId") UUID accountId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Hold h SET h.status = :toStatus, h.updatedAt = CURRENT_INSTANT " +
            "WHERE h.id = :id AND h.status = :fromStatus")
    int updateStatus(@Param("id") UUID id,
                     @Param("fromStatus") HoldStatus fromStatus,
                     @Param("toStatus") HoldStatus toStatus);
}
