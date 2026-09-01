package com.payflow.ledger.port;

import com.payflow.ledger.domain.LedgerEntry;
import com.payflow.ledger.domain.LedgerTransaction;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Port interface for append-only double-entry ledger persistence operations.
 */
public interface LedgerRepository {

    /**
     * Atomically records a ledger transaction and its corresponding balanced entries in the database.
     *
     * @param txn     LedgerTransaction entity
     * @param entries List of balanced LedgerEntry records
     */
    void createTransaction(LedgerTransaction txn, List<LedgerEntry> entries);

    /**
     * Finds a ledger transaction by its primary key ID.
     *
     * @param id Transaction UUID
     * @return Optional containing LedgerTransaction if found
     */
    Optional<LedgerTransaction> findById(UUID id);

    /**
     * Finds a ledger transaction by its unique idempotency key.
     *
     * @param idempotencyKey Idempotency key
     * @return Optional containing LedgerTransaction if found
     */
    Optional<LedgerTransaction> findByIdempotencyKey(String idempotencyKey);

    /**
     * Retrieves chronological ledger entries for a specific account, ordered by created_at DESC.
     *
     * @param accountId Account UUID
     * @param limit     Maximum number of entries to retrieve
     * @return List of LedgerEntry records
     */
    List<LedgerEntry> findEntriesByAccountId(UUID accountId, int limit);

    /**
     * Point-in-time balance query: returns the historical balance_after for an account at or before a given timestamp.
     *
     * @param accountId Account UUID
     * @param at        Target historical point-in-time timestamp
     * @return Optional containing historical balance if entries exist
     */
    Optional<Long> getBalanceAtTime(UUID accountId, Instant at);

    /**
     * Retrieves the latest balance for an account while acquiring a pessimistic write lock
     * on the latest ledger entry, serializing concurrent writes to this account's balance.
     *
     * @param accountId Account UUID
     * @return Optional containing current balance if entries exist, or empty if brand new
     */
    Optional<Long> getBalanceForUpdate(UUID accountId);

    /**
     * Finds all ledger entries belonging to a specific transaction.
     *
     * @param transactionId Transaction UUID
     * @return List of LedgerEntry records
     */
    List<LedgerEntry> findEntriesByTransactionId(UUID transactionId);
}

