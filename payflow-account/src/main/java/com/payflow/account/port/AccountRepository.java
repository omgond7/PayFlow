package com.payflow.account.port;

import com.payflow.account.domain.Account;
import com.payflow.account.domain.AccountType;

import java.util.Optional;
import java.util.UUID;

/**
 * Port interface for Account entity persistence operations.
 */
public interface AccountRepository {

    /**
     * Persists or updates the Account entity.
     *
     * @param account Account entity
     * @return persisted Account
     */
    Account save(Account account);

    /**
     * Finds an account by its unique primary key ID (read-only, no lock).
     *
     * @param id Account UUID
     * @return Optional containing Account if found
     */
    Optional<Account> findById(UUID id);

    /**
     * Finds an account by its unique primary key ID acquiring a pessimistic write lock (FOR UPDATE).
     *
     * @param id Account UUID
     * @return Optional containing Account if found
     */
    Optional<Account> findByIdForUpdate(UUID id);

    /**
     * Finds an account by owner, currency and account type.
     *
     * @param ownerId     Owner UUID
     * @param currency    Currency code (e.g. INR)
     * @param accountType AccountType (e.g. USER, MERCHANT)
     * @return Optional containing Account if found
     */
    Optional<Account> findByOwnerIdAndCurrencyAndAccountType(UUID ownerId, String currency, AccountType accountType);

    /**
     * Updates an account's balance atomically using Compare-And-Swap (CAS) on version.
     *
     * @param id         Account UUID
     * @param newBalance New balance
     * @param version    Expected current version
     * @return number of rows updated (1 if success, 0 if version mismatch)
     */
    int updateBalance(UUID id, long newBalance, int version);
}
