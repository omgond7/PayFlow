package com.payflow.account.port;

import com.payflow.account.domain.Hold;
import com.payflow.account.domain.HoldStatus;

import java.util.Optional;
import java.util.UUID;

/**
 * Port interface for Hold entity persistence operations.
 */
public interface HoldRepository {

    /**
     * Persists or updates a Hold entity.
     *
     * @param hold Hold entity
     * @return persisted Hold
     */
    Hold save(Hold hold);

    /**
     * Finds a hold by its unique primary key ID.
     *
     * @param id Hold UUID
     * @return Optional containing Hold if found
     */
    Optional<Hold> findById(UUID id);

    /**
     * Finds a hold by payment ID and status.
     *
     * @param paymentId Payment UUID
     * @param status    HoldStatus
     * @return Optional containing Hold if found
     */
    Optional<Hold> findByPaymentIdAndStatus(UUID paymentId, HoldStatus status);

    /**
     * Sums all currently active and non-expired holds for an account.
     *
     * @param accountId Account UUID
     * @return total active hold amount
     */
    long sumActiveHolds(UUID accountId);

    /**
     * Updates hold status using Compare-And-Swap (CAS).
     *
     * @param id         Hold UUID
     * @param fromStatus Current expected status
     * @param toStatus   Target status
     * @return number of rows updated
     */
    int updateStatus(UUID id, HoldStatus fromStatus, HoldStatus toStatus);
}
