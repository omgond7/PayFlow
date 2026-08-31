package com.payflow.account.adapter.out.persistence;

import com.payflow.account.domain.Account;
import com.payflow.account.domain.AccountType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository interface for Account entities with pessimistic locking and CAS updates.
 */
@Repository
public interface SpringDataAccountRepository extends JpaRepository<Account, UUID> {

    @Override
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.id = :id")
    Optional<Account> findById(@Param("id") UUID id);

    Optional<Account> findByOwnerIdAndCurrencyAndAccountType(UUID ownerId, String currency, AccountType accountType);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Account a SET a.balance = :newBalance, a.version = a.version + 1, a.updatedAt = CURRENT_INSTANT " +
            "WHERE a.id = :id AND a.version = :version")
    int updateBalance(@Param("id") UUID id,
                      @Param("newBalance") long newBalance,
                      @Param("version") int version);
}
