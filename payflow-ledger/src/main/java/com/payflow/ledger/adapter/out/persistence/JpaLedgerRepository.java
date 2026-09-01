package com.payflow.ledger.adapter.out.persistence;

import com.payflow.common.error.PayFlowException;
import com.payflow.ledger.domain.LedgerEntry;
import com.payflow.ledger.domain.LedgerTransaction;
import com.payflow.ledger.port.LedgerRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Append-only persistence adapter implementing LedgerRepository port.
 * STRICTLY APPEND-ONLY: DOES NOT CONTAIN ANY UPDATE OR DELETE QUERIES.
 */
@Repository
public class JpaLedgerRepository implements LedgerRepository {

    private final SpringDataLedgerTransactionRepository transactionRepository;
    private final SpringDataLedgerEntryRepository entryRepository;

    public JpaLedgerRepository(SpringDataLedgerTransactionRepository transactionRepository,
                               SpringDataLedgerEntryRepository entryRepository) {
        this.transactionRepository = transactionRepository;
        this.entryRepository = entryRepository;
    }

    @Override
    @Transactional
    public void createTransaction(LedgerTransaction txn, List<LedgerEntry> entries) {
        try {
            transactionRepository.save(txn);
            entryRepository.saveAll(entries);
            transactionRepository.flush();
            entryRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw PayFlowException.idempotent(
                    "Transaction already processed with idempotency key: " + txn.getIdempotencyKey()
            );
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LedgerTransaction> findById(UUID id) {
        return transactionRepository.findById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LedgerTransaction> findByIdempotencyKey(String idempotencyKey) {
        return transactionRepository.findByIdempotencyKey(idempotencyKey);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerEntry> findEntriesByAccountId(UUID accountId, int limit) {
        int effectiveLimit = limit > 0 ? limit : 50;
        return entryRepository.findByAccountIdOrderByCreatedAtDesc(accountId, PageRequest.of(0, effectiveLimit));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> getBalanceAtTime(UUID accountId, Instant at) {
        List<Long> balances = entryRepository.findBalanceAtTime(accountId, at, PageRequest.of(0, 1));
        return balances.isEmpty() ? Optional.empty() : Optional.of(balances.get(0));
    }

    @Override
    @Transactional
    public Optional<Long> getBalanceForUpdate(UUID accountId) {
        List<LedgerEntry> entries = entryRepository.findLatestForUpdate(accountId, PageRequest.of(0, 1));
        return entries.isEmpty() ? Optional.empty() : Optional.of(entries.get(0).getBalanceAfter());
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerEntry> findEntriesByTransactionId(UUID transactionId) {
        return entryRepository.findByTransactionId(transactionId);
    }
}

