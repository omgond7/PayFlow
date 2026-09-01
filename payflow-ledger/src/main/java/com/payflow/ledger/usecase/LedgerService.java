package com.payflow.ledger.usecase;

import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.OutboxWriter;
import com.payflow.ledger.domain.DoubleEntryFactory;
import com.payflow.ledger.domain.LedgerEntry;
import com.payflow.ledger.domain.LedgerTransaction;
import com.payflow.ledger.port.LedgerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Core application service managing the double-entry bookkeeping ledger.
 * Enforces balanced journal entries, atomic transactional recording, idempotency,
 * transaction reversals, and outbox event emission.
 */
@Service
public class LedgerService {

    private static final Logger log = LoggerFactory.getLogger(LedgerService.class);
    private static final String AGGREGATE_TYPE = "ledger";
    private static final String REVERSE_PREFIX = "reverse:";

    private final LedgerRepository ledgerRepository;
    private final OutboxWriter outboxWriter;

    @Autowired
    public LedgerService(LedgerRepository ledgerRepository, OutboxWriter outboxWriter) {
        this.ledgerRepository = Objects.requireNonNull(ledgerRepository, "ledgerRepository must not be null");
        this.outboxWriter = Objects.requireNonNull(outboxWriter, "outboxWriter must not be null");
    }

    /**
     * Posts a balanced double-entry transaction (debit on source account, credit on destination account).
     *
     * @param paymentId       associated payment UUID
     * @param sourceAccountId source account UUID (debited)
     * @param destAccountId   destination account UUID (credited)
     * @param amount          transfer magnitude in minor units
     * @param currency        3-letter ISO currency code
     * @param idempotencyKey  unique client/saga idempotency key
     * @param description     optional memo / narrative
     * @return PostTransactionResult indicating created transaction and idempotent replay status
     */
    @Transactional
    public PostTransactionResult postTransaction(
            UUID paymentId,
            UUID sourceAccountId,
            UUID destAccountId,
            long amount,
            String currency,
            String idempotencyKey,
            String description) {

        if (paymentId == null) {
            throw PayFlowException.validation("paymentId must not be null");
        }
        if (sourceAccountId == null) {
            throw PayFlowException.validation("sourceAccountId must not be null");
        }
        if (destAccountId == null) {
            throw PayFlowException.validation("destAccountId must not be null");
        }
        if (sourceAccountId.equals(destAccountId)) {
            throw PayFlowException.validation("sourceAccountId and destAccountId must be distinct");
        }
        if (amount <= 0) {
            throw PayFlowException.validation("Transfer amount must be strictly positive");
        }
        if (currency == null || currency.trim().length() != 3) {
            throw PayFlowException.validation("currency must be a valid 3-character ISO code");
        }
        if (idempotencyKey == null || idempotencyKey.trim().isEmpty()) {
            throw PayFlowException.validation("idempotencyKey must not be blank");
        }

        String normalizedKey = idempotencyKey.trim();
        String normalizedCurrency = currency.trim().toUpperCase();

        // Idempotency check
        Optional<LedgerTransaction> existing = ledgerRepository.findByIdempotencyKey(normalizedKey);
        if (existing.isPresent()) {
            log.info("Idempotent replay detected for ledger transaction with key: {}", normalizedKey);
            return new PostTransactionResult(existing.get(), true);
        }

        UUID txnId = UUID.randomUUID();
        LedgerTransaction txn = new LedgerTransaction(txnId, paymentId, normalizedKey, description);

        // Lock both accounts in deterministic ascending order to completely eliminate deadlocks
        UUID firstAccount = sourceAccountId.compareTo(destAccountId) < 0 ? sourceAccountId : destAccountId;
        UUID secondAccount = sourceAccountId.compareTo(destAccountId) < 0 ? destAccountId : sourceAccountId;

        long firstBalance = ledgerRepository.getBalanceForUpdate(firstAccount).orElse(0L);
        long secondBalance = ledgerRepository.getBalanceForUpdate(secondAccount).orElse(0L);

        long sourceBalance = sourceAccountId.equals(firstAccount) ? firstBalance : secondBalance;
        long destBalance = destAccountId.equals(firstAccount) ? firstBalance : secondBalance;

        long sourceBalanceAfter = sourceBalance - amount;
        long destBalanceAfter = destBalance + amount;

        List<LedgerEntry> entries = DoubleEntryFactory.createDoubleEntry(
                txnId,
                sourceAccountId,
                destAccountId,
                amount,
                normalizedCurrency,
                sourceBalanceAfter,
                destBalanceAfter
        );

        try {
            ledgerRepository.createTransaction(txn, entries);
        } catch (PayFlowException e) {
            // Check if concurrent transaction with same idempotency key committed in parallel
            Optional<LedgerTransaction> concurrentTxn = ledgerRepository.findByIdempotencyKey(normalizedKey);
            if (concurrentTxn.isPresent()) {
                log.info("Idempotent replay detected during concurrent race for key: {}", normalizedKey);
                return new PostTransactionResult(concurrentTxn.get(), true);
            }
            throw e;
        }

        Map<String, Object> eventPayload = Map.of(
                "transactionId", txn.getId().toString(),
                "paymentId", txn.getPaymentId().toString(),
                "sourceAccountId", sourceAccountId.toString(),
                "destAccountId", destAccountId.toString(),
                "amount", amount,
                "currency", normalizedCurrency,
                "idempotencyKey", txn.getIdempotencyKey(),
                "createdAt", txn.getCreatedAt().toString()
        );
        outboxWriter.insertEvent(AGGREGATE_TYPE, txn.getId().toString(), "LedgerTransactionPosted", eventPayload);

        log.info("Posted balanced double-entry transaction {} (payment={}) of amount {} {}",
                txn.getId(), paymentId, amount, normalizedCurrency);
        return new PostTransactionResult(txn, false);
    }

    /**
     * Reverses a previously posted ledger transaction using the {@code reverse:{original_idempotency_key}} pattern.
     * Enforces balanced reversal entries and records a reversal outbox event.
     *
     * @param paymentId              associated payment UUID
     * @param originalIdempotencyKey idempotency key of the original transaction to reverse
     * @param description            optional cancellation / reversal narrative
     * @return PostTransactionResult containing reversal transaction
     */
    @Transactional
    public PostTransactionResult reverseTransaction(
            UUID paymentId,
            String originalIdempotencyKey,
            String description) {

        if (originalIdempotencyKey == null || originalIdempotencyKey.trim().isEmpty()) {
            throw PayFlowException.validation("originalIdempotencyKey must not be blank");
        }

        String normalizedOriginalKey = originalIdempotencyKey.trim();
        String reversalKey = REVERSE_PREFIX + normalizedOriginalKey;

        // Idempotency check on reversal
        Optional<LedgerTransaction> existingReversal = ledgerRepository.findByIdempotencyKey(reversalKey);
        if (existingReversal.isPresent()) {
            log.info("Idempotent replay detected for reversal transaction with key: {}", reversalKey);
            return new PostTransactionResult(existingReversal.get(), true);
        }

        // Look up original transaction
        LedgerTransaction originalTxn = ledgerRepository.findByIdempotencyKey(normalizedOriginalKey)
                .orElseThrow(() -> PayFlowException.notFound(
                        "Original transaction not found for idempotency key: " + normalizedOriginalKey));

        List<LedgerEntry> originalEntries = ledgerRepository.findEntriesByTransactionId(originalTxn.getId());
        if (originalEntries.isEmpty()) {
            throw PayFlowException.internal(
                    "No ledger entries found for original transaction: " + originalTxn.getId(), null);
        }

        UUID reversalTxnId = UUID.randomUUID();
        UUID effectivePaymentId = paymentId != null ? paymentId : originalTxn.getPaymentId();
        String effectiveDescription = description != null ? description : "Reversal of " + originalTxn.getId();
        LedgerTransaction reversalTxn = new LedgerTransaction(
                reversalTxnId, effectivePaymentId, reversalKey, effectiveDescription);

        // Generate inverse entries: each entry amount negated, balance_after updated
        List<LedgerEntry> reversalEntries = new ArrayList<>(originalEntries.size());
        for (LedgerEntry orig : originalEntries) {
            long revAmount = -orig.getAmount();
            long currentBalance = ledgerRepository.getBalanceForUpdate(orig.getAccountId()).orElse(0L);
            long balanceAfter = currentBalance + revAmount;

            reversalEntries.add(new LedgerEntry(
                    reversalTxnId,
                    orig.getAccountId(),
                    revAmount,
                    orig.getCurrency(),
                    balanceAfter
            ));
        }

        DoubleEntryFactory.validate(reversalEntries);
        try {
            ledgerRepository.createTransaction(reversalTxn, reversalEntries);
        } catch (PayFlowException e) {
            Optional<LedgerTransaction> concurrentReversal = ledgerRepository.findByIdempotencyKey(reversalKey);
            if (concurrentReversal.isPresent()) {
                log.info("Idempotent replay detected during concurrent race for reversal key: {}", reversalKey);
                return new PostTransactionResult(concurrentReversal.get(), true);
            }
            throw e;
        }

        Map<String, Object> eventPayload = Map.of(
                "reversalTransactionId", reversalTxn.getId().toString(),
                "originalTransactionId", originalTxn.getId().toString(),
                "originalIdempotencyKey", normalizedOriginalKey,
                "reversalIdempotencyKey", reversalKey,
                "paymentId", effectivePaymentId.toString(),
                "createdAt", reversalTxn.getCreatedAt().toString()
        );
        outboxWriter.insertEvent(AGGREGATE_TYPE, reversalTxn.getId().toString(), "LedgerTransactionReversed", eventPayload);

        log.info("Successfully posted reversal transaction {} for original key {}",
                reversalTxn.getId(), normalizedOriginalKey);
        return new PostTransactionResult(reversalTxn, false);
    }

    /**
     * Retrieves chronological entries for an account.
     *
     * @param accountId Account UUID
     * @param limit     maximum number of entries (clamped to max 500)
     * @return List of LedgerEntry records
     */
    @Transactional(readOnly = true)
    public List<LedgerEntry> getEntries(UUID accountId, int limit) {
        if (accountId == null) {
            throw PayFlowException.validation("accountId must not be null");
        }
        int effectiveLimit = (limit > 0 && limit <= 500) ? limit : 50;
        return ledgerRepository.findEntriesByAccountId(accountId, effectiveLimit);
    }

    /**
     * Point-in-time balance query: returns the historical balance_after at or before a given timestamp.
     *
     * @param accountId Account UUID
     * @param at        Target timestamp (defaults to current instant if null)
     * @return Optional containing historical balance if entries exist
     */
    @Transactional(readOnly = true)
    public Optional<Long> getBalanceAtTime(UUID accountId, Instant at) {
        if (accountId == null) {
            throw PayFlowException.validation("accountId must not be null");
        }
        Instant effectiveAt = at != null ? at : Instant.now();
        return ledgerRepository.getBalanceAtTime(accountId, effectiveAt);
    }
}
