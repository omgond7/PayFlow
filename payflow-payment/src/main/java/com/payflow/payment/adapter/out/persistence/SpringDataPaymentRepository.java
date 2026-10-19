package com.payflow.payment.adapter.out.persistence;

import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository interface for Payment entities.
 */
@Repository
public interface SpringDataPaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = :toStatus, p.version = p.version + 1, p.updatedAt = CURRENT_INSTANT " +
            "WHERE p.id = :id AND p.status = :fromStatus AND p.version = :version")
    int updateStatus(@Param("id") UUID id,
                     @Param("fromStatus") PaymentStatus fromStatus,
                     @Param("toStatus") PaymentStatus toStatus,
                     @Param("version") int version);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Payment p SET p.errorMessage = :errorMessage, p.updatedAt = CURRENT_INSTANT WHERE p.id = :id")
    void setError(@Param("id") UUID id, @Param("errorMessage") String errorMessage);

    java.util.List<Payment> findByStatusInAndUpdatedAtBefore(java.util.Collection<PaymentStatus> statuses, java.time.Instant updatedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Payment p SET p.version = p.version + 1, p.updatedAt = CURRENT_INSTANT " +
            "WHERE p.id = :id AND p.version = :version AND p.updatedAt <= :cutoff")
    int claimForRecovery(@Param("id") UUID id, @Param("version") int version, @Param("cutoff") java.time.Instant cutoff);
}

