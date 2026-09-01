package com.payflow.account.adapter.out.persistence;

import com.payflow.account.domain.Account;
import com.payflow.account.domain.AccountType;
import com.payflow.account.port.AccountRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence adapter implementing AccountRepository port via Spring Data JPA.
 */
@Repository
public class JpaAccountRepository implements AccountRepository {

    private final SpringDataAccountRepository repository;

    public JpaAccountRepository(SpringDataAccountRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public Account save(Account account) {
        return repository.save(account);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Account> findById(UUID id) {
        return repository.findById(id);
    }

    @Override
    @Transactional
    public Optional<Account> findByIdForUpdate(UUID id) {
        return repository.findByIdForUpdate(id);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Account> findByOwnerIdAndCurrencyAndAccountType(UUID ownerId, String currency, AccountType accountType) {
        return repository.findByOwnerIdAndCurrencyAndAccountType(ownerId, currency, accountType);
    }

    @Override
    @Transactional
    public int updateBalance(UUID id, long newBalance, int version) {
        return repository.updateBalance(id, newBalance, version);
    }
}
