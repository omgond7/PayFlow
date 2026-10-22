package com.payflow.ledger.adapter.out.persistence;

import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.ledger.LedgerApplication;
import com.payflow.ledger.domain.DoubleEntryFactory;
import com.payflow.ledger.domain.LedgerEntry;
import com.payflow.ledger.domain.LedgerTransaction;
import com.payflow.ledger.port.LedgerRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 42: Integration Tests for LedgerRepository with real PostgreSQL via Testcontainers.
 * Validates append-only immutable invariants, atomic double-entry persistence, idempotency, and historical balance-at-time queries.
 */
@SpringBootTest(classes = LedgerApplication.class)
@Testcontainers(disabledWithoutDocker = true)
public class LedgerRepositoryPostgresIntegrationTest {

    @Container
    @SuppressWarnings("resource")
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("payflow_ledger_test")
            .withUsername("payflow")
            .withPassword("payflow_test");

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private LedgerRepository ledgerRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Nested
    @DisplayName("Atomic Double-Entry & Idempotency Tests")
    class AtomicDoubleEntryTests {

        @Test
        @DisplayName("1. createTransaction atomically persists transaction and balanced ledger entries to PostgreSQL")
        void testCreateTransactionSuccess() {
            UUID txnId = UUID.randomUUID();
            UUID paymentId = UUID.randomUUID();
            UUID sourceAccountId = UUID.randomUUID();
            UUID destAccountId = UUID.randomUUID();
            String idempotencyKey = "pg-tx-idemp-" + UUID.randomUUID();

            LedgerTransaction txn = new LedgerTransaction(
                    txnId, paymentId, idempotencyKey, "Transfer between accounts"
            );

            List<LedgerEntry> entries = DoubleEntryFactory.createDoubleEntry(
                    txnId, sourceAccountId, destAccountId, 5000L, "INR", 15000L, 25000L
            );

            ledgerRepository.createTransaction(txn, entries);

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
        @DisplayName("2. createTransaction with duplicate idempotency key throws PayFlowException (IDEMPOTENT_REPLAY)")
        void testDuplicateIdempotencyKeyThrowsIdempotentException() {
            UUID txnId1 = UUID.randomUUID();
            UUID txnId2 = UUID.randomUUID();
            String duplicateKey = "pg-idemp-dup-" + UUID.randomUUID();

            LedgerTransaction txn1 = new LedgerTransaction(txnId1, UUID.randomUUID(), duplicateKey, "First attempt");
            List<LedgerEntry> entries1 = DoubleEntryFactory.createDoubleEntry(
                    txnId1, UUID.randomUUID(), UUID.randomUUID(), 1000L, "INR", 9000L, 11000L
            );
            ledgerRepository.createTransaction(txn1, entries1);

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
    }

    @Nested
    @DisplayName("Historical Balance-At-Time Queries")
    class BalanceAtTimeTests {

        @Test
        @DisplayName("3. getBalanceAtTime accurately returns historical balance at or before specified timestamp")
        void testGetBalanceAtTimeHistoricalQuery() {
            UUID accountId = UUID.randomUUID();
            UUID otherAccountId = UUID.randomUUID();

            Instant t0 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(60, ChronoUnit.MINUTES);
            Instant t1 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(40, ChronoUnit.MINUTES);
            Instant t2 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(20, ChronoUnit.MINUTES);

            // Step 1: Initial deposit of 1000 at t0 -> balance = 1000
            UUID txn1Id = UUID.randomUUID();
            LedgerTransaction txn1 = new LedgerTransaction(txn1Id, UUID.randomUUID(), "pg-pt-k1-" + txn1Id, "Initial", t0);
            List<LedgerEntry> entries1 = List.of(
                    new LedgerEntry(null, txn1Id, accountId, 1000L, "INR", 1000L, t0),
                    new LedgerEntry(null, txn1Id, otherAccountId, -1000L, "INR", 9000L, t0)
            );
            ledgerRepository.createTransaction(txn1, entries1);

            // Step 2: Transfer of +500 at t1 -> balance = 1500
            UUID txn2Id = UUID.randomUUID();
            LedgerTransaction txn2 = new LedgerTransaction(txn2Id, UUID.randomUUID(), "pg-pt-k2-" + txn2Id, "Topup", t1);
            List<LedgerEntry> entries2 = List.of(
                    new LedgerEntry(null, txn2Id, accountId, 500L, "INR", 1500L, t1),
                    new LedgerEntry(null, txn2Id, otherAccountId, -500L, "INR", 8500L, t1)
            );
            ledgerRepository.createTransaction(txn2, entries2);

            // Step 3: Deduction of -300 at t2 -> balance = 1200
            UUID txn3Id = UUID.randomUUID();
            LedgerTransaction txn3 = new LedgerTransaction(txn3Id, UUID.randomUUID(), "pg-pt-k3-" + txn3Id, "Payment", t2);
            List<LedgerEntry> entries3 = List.of(
                    new LedgerEntry(null, txn3Id, accountId, -300L, "INR", 1200L, t2),
                    new LedgerEntry(null, txn3Id, otherAccountId, 300L, "INR", 8800L, t2)
            );
            ledgerRepository.createTransaction(txn3, entries3);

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

    @Nested
    @DisplayName("Append-Only Invariant & Query Ordering")
    class AppendOnlyAndOrderingTests {

        @Test
        @DisplayName("4. Append-Only Invariant: ledger row count strictly increases on new transactions")
        void testAppendOnlyRowCountStrictlyIncreases() {
            Integer initialEntryCount = jdbcTemplate.queryForObject("SELECT count(*) FROM ledger_entries", Integer.class);
            Integer initialTxnCount = jdbcTemplate.queryForObject("SELECT count(*) FROM ledger_transactions", Integer.class);

            assertNotNull(initialEntryCount);
            assertNotNull(initialTxnCount);

            UUID txnId = UUID.randomUUID();
            LedgerTransaction txn = new LedgerTransaction(txnId, UUID.randomUUID(), "append-only-" + txnId, "Audit test");
            List<LedgerEntry> entries = DoubleEntryFactory.createDoubleEntry(
                    txnId, UUID.randomUUID(), UUID.randomUUID(), 3000L, "INR", 7000L, 13000L
            );

            ledgerRepository.createTransaction(txn, entries);

            Integer afterEntryCount = jdbcTemplate.queryForObject("SELECT count(*) FROM ledger_entries", Integer.class);
            Integer afterTxnCount = jdbcTemplate.queryForObject("SELECT count(*) FROM ledger_transactions", Integer.class);

            assertNotNull(afterEntryCount);
            assertNotNull(afterTxnCount);

            assertEquals(initialTxnCount + 1, afterTxnCount, "Transaction table must strictly append 1 row");
            assertEquals(initialEntryCount + 2, afterEntryCount, "Ledger entries table must strictly append 2 rows");
        }

        @Test
        @DisplayName("5. findEntriesByAccountId returns entries in strict reverse chronological order and respects limit")
        void testFindEntriesOrderingAndLimit() {
            UUID accountId = UUID.randomUUID();
            UUID otherAccountId = UUID.randomUUID();

            Instant t1 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(30, ChronoUnit.MINUTES);
            Instant t2 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(20, ChronoUnit.MINUTES);
            Instant t3 = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(10, ChronoUnit.MINUTES);

            // Txn 1
            UUID txn1Id = UUID.randomUUID();
            LedgerTransaction txn1 = new LedgerTransaction(txn1Id, UUID.randomUUID(), "ord-k1-" + txn1Id, "Txn 1", t1);
            List<LedgerEntry> entries1 = List.of(
                    new LedgerEntry(null, txn1Id, accountId, 1000L, "INR", 1000L, t1),
                    new LedgerEntry(null, txn1Id, otherAccountId, -1000L, "INR", 9000L, t1)
            );
            ledgerRepository.createTransaction(txn1, entries1);

            // Txn 2
            UUID txn2Id = UUID.randomUUID();
            LedgerTransaction txn2 = new LedgerTransaction(txn2Id, UUID.randomUUID(), "ord-k2-" + txn2Id, "Txn 2", t2);
            List<LedgerEntry> entries2 = List.of(
                    new LedgerEntry(null, txn2Id, accountId, 2000L, "INR", 3000L, t2),
                    new LedgerEntry(null, txn2Id, otherAccountId, -2000L, "INR", 7000L, t2)
            );
            ledgerRepository.createTransaction(txn2, entries2);

            // Txn 3
            UUID txn3Id = UUID.randomUUID();
            LedgerTransaction txn3 = new LedgerTransaction(txn3Id, UUID.randomUUID(), "ord-k3-" + txn3Id, "Txn 3", t3);
            List<LedgerEntry> entries3 = List.of(
                    new LedgerEntry(null, txn3Id, accountId, -500L, "INR", 2500L, t3),
                    new LedgerEntry(null, txn3Id, otherAccountId, 500L, "INR", 7500L, t3)
            );
            ledgerRepository.createTransaction(txn3, entries3);

            // Limit = 2
            List<LedgerEntry> limitedEntries = ledgerRepository.findEntriesByAccountId(accountId, 2);
            assertEquals(2, limitedEntries.size());
            assertEquals(-500L, limitedEntries.get(0).getAmount(), "Most recent entry must be first");
            assertEquals(2000L, limitedEntries.get(1).getAmount(), "Second most recent entry must be second");

            // Limit = 10
            List<LedgerEntry> allEntries = ledgerRepository.findEntriesByAccountId(accountId, 10);
            assertEquals(3, allEntries.size());
            assertEquals(-500L, allEntries.get(0).getAmount());
            assertEquals(2000L, allEntries.get(1).getAmount());
            assertEquals(1000L, allEntries.get(2).getAmount());
        }
    }
}
