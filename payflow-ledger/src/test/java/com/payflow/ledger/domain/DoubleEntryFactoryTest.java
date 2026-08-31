package com.payflow.ledger.domain;

import com.payflow.ledger.port.LedgerRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DoubleEntryFactoryTest {

    @Test
    @DisplayName("createDoubleEntry produces two entries summing to 0")
    void testCreateDoubleEntryProducesBalancedPair() {
        UUID txnId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        long amount = 5000L;
        String currency = "INR";
        long sourceBalanceAfter = 15000L;
        long destBalanceAfter = 25000L;

        List<LedgerEntry> entries = DoubleEntryFactory.createDoubleEntry(
                txnId,
                sourceAccountId,
                destAccountId,
                amount,
                currency,
                sourceBalanceAfter,
                destBalanceAfter
        );

        assertNotNull(entries);
        assertEquals(2, entries.size(), "Must produce exactly two ledger entries (debit and credit)");

        // Debit entry (source account)
        LedgerEntry debitEntry = entries.get(0);
        assertEquals(txnId, debitEntry.getTransactionId());
        assertEquals(sourceAccountId, debitEntry.getAccountId());
        assertEquals(-5000L, debitEntry.getAmount());
        assertEquals(currency, debitEntry.getCurrency());
        assertEquals(sourceBalanceAfter, debitEntry.getBalanceAfter());

        // Credit entry (destination account)
        LedgerEntry creditEntry = entries.get(1);
        assertEquals(txnId, creditEntry.getTransactionId());
        assertEquals(destAccountId, creditEntry.getAccountId());
        assertEquals(5000L, creditEntry.getAmount());
        assertEquals(currency, creditEntry.getCurrency());
        assertEquals(destBalanceAfter, creditEntry.getBalanceAfter());

        // Verify zero sum invariant
        long sum = entries.stream().mapToLong(LedgerEntry::getAmount).sum();
        assertEquals(0L, sum, "Double-entry entries must sum to exactly zero");
    }

    @Test
    @DisplayName("validate returns no error for balanced entries")
    void testValidateSucceedsForBalancedEntries() {
        UUID txnId = UUID.randomUUID();
        List<LedgerEntry> entries = List.of(
                new LedgerEntry(txnId, UUID.randomUUID(), -1200L, "INR", 8800L),
                new LedgerEntry(txnId, UUID.randomUUID(), 1200L, "INR", 11200L)
        );

        DoubleEntryFactory.validate(entries); // Should not throw
    }

    @Test
    @DisplayName("validate throws IllegalArgumentException for unbalanced entries")
    void testValidateThrowsForUnbalancedEntries() {
        UUID txnId = UUID.randomUUID();
        List<LedgerEntry> unbalancedEntries = List.of(
                new LedgerEntry(txnId, UUID.randomUUID(), -1000L, "INR", 9000L),
                new LedgerEntry(txnId, UUID.randomUUID(), 500L, "INR", 10500L)
        );

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> DoubleEntryFactory.validate(unbalancedEntries)
        );
        assertTrue(ex.getMessage().contains("must equal 0"));
    }

    @Test
    @DisplayName("validate throws IllegalArgumentException for null or empty entries list")
    void testValidateThrowsForNullOrEmpty() {
        assertThrows(IllegalArgumentException.class, () -> DoubleEntryFactory.validate(null));
        assertThrows(IllegalArgumentException.class, () -> DoubleEntryFactory.validate(List.of()));
    }

    @Test
    @DisplayName("createDoubleEntry throws for zero or negative amount")
    void testCreateDoubleEntryThrowsForNonPositiveAmount() {
        UUID txnId = UUID.randomUUID();
        UUID src = UUID.randomUUID();
        UUID dest = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class, () ->
                DoubleEntryFactory.createDoubleEntry(txnId, src, dest, 0L, "INR", 100L, 100L)
        );

        assertThrows(IllegalArgumentException.class, () ->
                DoubleEntryFactory.createDoubleEntry(txnId, src, dest, -500L, "INR", 100L, 100L)
        );
    }

    @Test
    @DisplayName("LedgerTransaction entity properties and lifecycle")
    void testLedgerTransactionEntity() {
        UUID id = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        String idempotencyKey = "txn-idem-123";
        String description = "Transfer payment";

        LedgerTransaction txn = new LedgerTransaction(id, paymentId, idempotencyKey, description);
        assertEquals(id, txn.getId());
        assertEquals(paymentId, txn.getPaymentId());
        assertEquals(idempotencyKey, txn.getIdempotencyKey());
        assertEquals(description, txn.getDescription());
        assertNotNull(txn.getCreatedAt());
        assertTrue(txn.toString().contains(idempotencyKey));
    }

    @Test
    @DisplayName("LedgerRepository port interface method signatures")
    void testLedgerRepositoryPortSignatures() throws NoSuchMethodException {
        Class<LedgerRepository> clazz = LedgerRepository.class;
        assertTrue(clazz.isInterface());

        Method createTxn = clazz.getMethod("createTransaction", LedgerTransaction.class, List.class);
        assertNotNull(createTxn);

        Method findById = clazz.getMethod("findById", UUID.class);
        assertEquals(Optional.class, findById.getReturnType());

        Method findByIdempotencyKey = clazz.getMethod("findByIdempotencyKey", String.class);
        assertEquals(Optional.class, findByIdempotencyKey.getReturnType());

        Method findEntries = clazz.getMethod("findEntriesByAccountId", UUID.class, int.class);
        assertEquals(List.class, findEntries.getReturnType());

        Method getBalanceAtTime = clazz.getMethod("getBalanceAtTime", UUID.class, Instant.class);
        assertEquals(Optional.class, getBalanceAtTime.getReturnType());
    }
}
