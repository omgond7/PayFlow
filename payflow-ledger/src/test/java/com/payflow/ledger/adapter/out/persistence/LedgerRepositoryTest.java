package com.payflow.ledger.adapter.out.persistence;

import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.ledger.domain.DoubleEntryFactory;
import com.payflow.ledger.domain.LedgerEntry;
import com.payflow.ledger.domain.LedgerTransaction;
import com.payflow.ledger.port.LedgerRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import(JpaLedgerRepository.class)
@TestPropertySource(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.generate-ddl=true"
})
public class LedgerRepositoryTest {

    @Autowired
    private LedgerRepository ledgerRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("createTransaction atomically persists transaction and balanced ledger entries")
    void testCreateTransactionSuccess() {
        UUID txnId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        String idempotencyKey = "tx-idemp-" + UUID.randomUUID();

        LedgerTransaction txn = new LedgerTransaction(
                txnId, paymentId, idempotencyKey, "Transfer between accounts"
        );

        List<LedgerEntry> entries = DoubleEntryFactory.createDoubleEntry(
                txnId, sourceAccountId, destAccountId, 5000L, "INR", 15000L, 25000L
        );

        ledgerRepository.createTransaction(txn, entries);
        entityManager.flush();
        entityManager.clear();

        Optional<LedgerTransaction> foundTxn = ledgerRepository.findById(txnId);
        assertTrue(foundTxn.isPresent());
        assertEquals(idempotencyKey, foundTxn.get().getIdempotencyKey());
        assertEquals("Transfer between accounts", foundTxn.get().getDescription());

        List<LedgerEntry> sourceEntries = ledgerRepository.findEntriesByAccountId(sourceAccountId, 10);
        assertEquals(1, sourceEntries.size());
        assertEquals(-5000L, sourceEntries.get(0).getAmount());
        assertEquals(15000L, sourceEntries.get(0).getBalanceAfter());

        List<LedgerEntry> destEntries = ledgerRepository.findEntriesByAccountId(destAccountId, 10);
        assertEquals(1, destEntries.size());
        assertEquals(5000L, destEntries.get(0).getAmount());
        assertEquals(25000L, destEntries.get(0).getBalanceAfter());
    }

    @Test
    @DisplayName("createTransaction with duplicate idempotency key throws PayFlowException with IDEMPOTENT_REPLAY")
    void testDuplicateIdempotencyKeyThrowsIdempotentException() {
        UUID txnId1 = UUID.randomUUID();
        UUID txnId2 = UUID.randomUUID();
        String duplicateKey = "idemp-duplicate-" + UUID.randomUUID();

        LedgerTransaction txn1 = new LedgerTransaction(txnId1, UUID.randomUUID(), duplicateKey, "First attempt");
        List<LedgerEntry> entries1 = DoubleEntryFactory.createDoubleEntry(
                txnId1, UUID.randomUUID(), UUID.randomUUID(), 1000L, "INR", 9000L, 11000L
        );
        ledgerRepository.createTransaction(txn1, entries1);
        entityManager.flush();

        LedgerTransaction txn2 = new LedgerTransaction(txnId2, UUID.randomUUID(), duplicateKey, "Second attempt");
        List<LedgerEntry> entries2 = DoubleEntryFactory.createDoubleEntry(
                txnId2, UUID.randomUUID(), UUID.randomUUID(), 1000L, "INR", 8000L, 12000L
        );

        PayFlowException exception = assertThrows(PayFlowException.class, () -> {
            ledgerRepository.createTransaction(txn2, entries2);
        });

        assertEquals(ErrorCode.IDEMPOTENT_REPLAY, exception.getCode());
        assertTrue(exception.getMessage().contains(duplicateKey));
    }

    @Test
    @DisplayName("findEntriesByAccountId respects limit and returns entries in reverse chronological order")
    void testFindEntriesByAccountIdOrderingAndLimit() {
        UUID accountId = UUID.randomUUID();
        UUID otherAccountId = UUID.randomUUID();

        Instant t1 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(30, ChronoUnit.MINUTES);
        Instant t2 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(20, ChronoUnit.MINUTES);
        Instant t3 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(10, ChronoUnit.MINUTES);

        // Transaction 1
        UUID txn1Id = UUID.randomUUID();
        LedgerTransaction txn1 = new LedgerTransaction(txn1Id, UUID.randomUUID(), "k1-" + txn1Id, "Txn 1", t1);
        List<LedgerEntry> entries1 = List.of(
                new LedgerEntry(null, txn1Id, accountId, 1000L, "INR", 1000L, t1),
                new LedgerEntry(null, txn1Id, otherAccountId, -1000L, "INR", 9000L, t1)
        );
        ledgerRepository.createTransaction(txn1, entries1);

        // Transaction 2
        UUID txn2Id = UUID.randomUUID();
        LedgerTransaction txn2 = new LedgerTransaction(txn2Id, UUID.randomUUID(), "k2-" + txn2Id, "Txn 2", t2);
        List<LedgerEntry> entries2 = List.of(
                new LedgerEntry(null, txn2Id, accountId, 2000L, "INR", 3000L, t2),
                new LedgerEntry(null, txn2Id, otherAccountId, -2000L, "INR", 7000L, t2)
        );
        ledgerRepository.createTransaction(txn2, entries2);

        // Transaction 3
        UUID txn3Id = UUID.randomUUID();
        LedgerTransaction txn3 = new LedgerTransaction(txn3Id, UUID.randomUUID(), "k3-" + txn3Id, "Txn 3", t3);
        List<LedgerEntry> entries3 = List.of(
                new LedgerEntry(null, txn3Id, accountId, -500L, "INR", 2500L, t3),
                new LedgerEntry(null, txn3Id, otherAccountId, 500L, "INR", 7500L, t3)
        );
        ledgerRepository.createTransaction(txn3, entries3);

        entityManager.flush();
        entityManager.clear();

        // Limit = 2
        List<LedgerEntry> limitedEntries = ledgerRepository.findEntriesByAccountId(accountId, 2);
        assertEquals(2, limitedEntries.size());
        assertEquals(-500L, limitedEntries.get(0).getAmount(), "Most recent entry should be first");
        assertEquals(2000L, limitedEntries.get(1).getAmount(), "Second most recent entry should be second");

        // Limit = 10
        List<LedgerEntry> allEntries = ledgerRepository.findEntriesByAccountId(accountId, 10);
        assertEquals(3, allEntries.size());
        assertEquals(-500L, allEntries.get(0).getAmount());
        assertEquals(2000L, allEntries.get(1).getAmount());
        assertEquals(1000L, allEntries.get(2).getAmount());
    }

    @Test
    @DisplayName("getBalanceAtTime accurately returns historical balance at or before specified timestamp")
    void testGetBalanceAtTimeHistoricalQuery() {
        // Pinned to millisecond precision: Instant.now() has nanosecond precision on Linux but the database
        // keeps microseconds and rounds, so an unpinned timestamp can be stored a hair after the value the
        // "exactly at t0" query below compares against.
        UUID accountId = UUID.randomUUID();
        UUID otherAccountId = UUID.randomUUID();

        Instant t0 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(60, ChronoUnit.MINUTES);
        Instant t1 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(40, ChronoUnit.MINUTES);
        Instant t2 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(20, ChronoUnit.MINUTES);

        // Step 1: Initial deposit of 1000 at t0 -> balance = 1000
        UUID txn1Id = UUID.randomUUID();
        LedgerTransaction txn1 = new LedgerTransaction(txn1Id, UUID.randomUUID(), "pt-k1-" + txn1Id, "Initial", t0);
        List<LedgerEntry> entries1 = List.of(
                new LedgerEntry(null, txn1Id, accountId, 1000L, "INR", 1000L, t0),
                new LedgerEntry(null, txn1Id, otherAccountId, -1000L, "INR", 9000L, t0)
        );
        ledgerRepository.createTransaction(txn1, entries1);

        // Step 2: Transfer of +500 at t1 -> balance = 1500
        UUID txn2Id = UUID.randomUUID();
        LedgerTransaction txn2 = new LedgerTransaction(txn2Id, UUID.randomUUID(), "pt-k2-" + txn2Id, "Topup", t1);
        List<LedgerEntry> entries2 = List.of(
                new LedgerEntry(null, txn2Id, accountId, 500L, "INR", 1500L, t1),
                new LedgerEntry(null, txn2Id, otherAccountId, -500L, "INR", 8500L, t1)
        );
        ledgerRepository.createTransaction(txn2, entries2);

        // Step 3: Deduction of -300 at t2 -> balance = 1200
        UUID txn3Id = UUID.randomUUID();
        LedgerTransaction txn3 = new LedgerTransaction(txn3Id, UUID.randomUUID(), "pt-k3-" + txn3Id, "Payment", t2);
        List<LedgerEntry> entries3 = List.of(
                new LedgerEntry(null, txn3Id, accountId, -300L, "INR", 1200L, t2),
                new LedgerEntry(null, txn3Id, otherAccountId, 300L, "INR", 8800L, t2)
        );
        ledgerRepository.createTransaction(txn3, entries3);

        entityManager.flush();
        entityManager.clear();

        // 1. Point before any transactions occurred
        Optional<Long> balanceBeforeT0 = ledgerRepository.getBalanceAtTime(accountId, t0.minus(10, ChronoUnit.MINUTES));
        assertFalse(balanceBeforeT0.isPresent(), "No balance should exist before t0");

        // 2. Exactly at t0
        Optional<Long> balanceAtT0 = ledgerRepository.getBalanceAtTime(accountId, t0);
        assertTrue(balanceAtT0.isPresent());
        assertEquals(1000L, balanceAtT0.get());

        // 3. Between t0 and t1 (e.g. t0 + 10 mins)
        Optional<Long> balanceBetweenT0AndT1 = ledgerRepository.getBalanceAtTime(accountId, t0.plus(10, ChronoUnit.MINUTES));
        assertTrue(balanceBetweenT0AndT1.isPresent());
        assertEquals(1000L, balanceBetweenT0AndT1.get());

        // 4. Exactly at t1
        Optional<Long> balanceAtT1 = ledgerRepository.getBalanceAtTime(accountId, t1);
        assertTrue(balanceAtT1.isPresent());
        assertEquals(1500L, balanceAtT1.get());

        // 5. Point in time after t2 (e.g. now)
        Optional<Long> currentBalance = ledgerRepository.getBalanceAtTime(accountId, Instant.now());
        assertTrue(currentBalance.isPresent());
        assertEquals(1200L, currentBalance.get());
    }
}
