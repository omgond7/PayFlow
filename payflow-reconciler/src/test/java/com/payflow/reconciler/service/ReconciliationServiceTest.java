package com.payflow.reconciler.service;

import com.payflow.reconciler.domain.MismatchType;
import com.payflow.reconciler.domain.ReconciliationReport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ReconciliationServiceTest {

    private JdbcTemplate jdbcTemplate;
    private ReconciliationServiceImpl reconciliationService;

    @BeforeEach
    void setUp() {
        DataSource dataSource = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .build();
        jdbcTemplate = new JdbcTemplate(dataSource);

        // Create test schema tables
        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS payments (
                id UUID PRIMARY KEY,
                amount BIGINT NOT NULL,
                currency VARCHAR(3) NOT NULL,
                source_account_id UUID NOT NULL,
                dest_account_id UUID NOT NULL,
                status VARCHAR(50) NOT NULL,
                completed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            );
        """);

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS ledger_transactions (
                id UUID PRIMARY KEY,
                payment_id UUID NOT NULL,
                idempotency_key VARCHAR(255) NOT NULL
            );
        """);

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS ledger_entries (
                id BIGINT AUTO_INCREMENT PRIMARY KEY,
                transaction_id UUID NOT NULL,
                account_id UUID NOT NULL,
                amount BIGINT NOT NULL,
                currency VARCHAR(3) NOT NULL,
                balance_after BIGINT NOT NULL
            );
        """);

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS outbox_events (
                id BIGINT AUTO_INCREMENT PRIMARY KEY,
                aggregate_type VARCHAR(100) NOT NULL,
                aggregate_id VARCHAR(100) NOT NULL,
                event_type VARCHAR(100) NOT NULL,
                payload VARCHAR(2000) NOT NULL
            );
        """);

        // Clean tables
        jdbcTemplate.execute("DELETE FROM ledger_entries");
        jdbcTemplate.execute("DELETE FROM ledger_transactions");
        jdbcTemplate.execute("DELETE FROM outbox_events");
        jdbcTemplate.execute("DELETE FROM payments");

        reconciliationService = new ReconciliationServiceImpl(jdbcTemplate, 1000, 0);
    }

    @Test
    @DisplayName("Should detect zero mismatches when all completed payments match double-entry ledger and outbox")
    void testReconciliation_AllMatching() {
        UUID paymentId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        UUID ledgerTxnId = UUID.randomUUID();
        long amount = 5000L;

        insertPayment(paymentId, amount, sourceAccountId, destAccountId, "COMPLETED");
        insertLedgerTransaction(ledgerTxnId, paymentId);
        insertLedgerEntry(ledgerTxnId, sourceAccountId, -amount, 95000L);
        insertLedgerEntry(ledgerTxnId, destAccountId, amount, 105000L);
        insertOutboxEvent("payment", paymentId.toString(), "payment.completed");

        ReconciliationReport report = reconciliationService.reconcile();

        assertNotNull(report);
        assertEquals(1, report.checkedCount());
        assertEquals(0, report.mismatchCount());
        assertFalse(report.hasMismatches());
        assertTrue(report.mismatches().isEmpty());
    }

    @Test
    @DisplayName("Should iterate through multiple batches using keyset pagination seamlessly")
    void testReconciliation_KeysetPagination_MultipleBatches() {
        ReconciliationServiceImpl pagedReconciler = new ReconciliationServiceImpl(jdbcTemplate, 2, 0);

        for (int i = 0; i < 5; i++) {
            UUID paymentId = UUID.randomUUID();
            UUID sourceAccountId = UUID.randomUUID();
            UUID destAccountId = UUID.randomUUID();
            UUID ledgerTxnId = UUID.randomUUID();
            long amount = 1000L * (i + 1);

            insertPayment(paymentId, amount, sourceAccountId, destAccountId, "COMPLETED");
            insertLedgerTransaction(ledgerTxnId, paymentId);
            insertLedgerEntry(ledgerTxnId, sourceAccountId, -amount, 100000L - amount);
            insertLedgerEntry(ledgerTxnId, destAccountId, amount, 100000L + amount);
            insertOutboxEvent("payment", paymentId.toString(), "payment.completed");
        }

        ReconciliationReport report = pagedReconciler.reconcile();

        assertNotNull(report);
        assertEquals(5, report.checkedCount());
        assertEquals(0, report.mismatchCount());
        assertFalse(report.hasMismatches());
    }

    @Test
    @DisplayName("Should respect lookbackMinutes window and filter out older records")
    void testReconciliation_LookbackWindowFilter() {
        ReconciliationServiceImpl lookbackReconciler = new ReconciliationServiceImpl(jdbcTemplate, 100, 60);

        UUID recentPaymentId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        UUID ledgerTxnId = UUID.randomUUID();
        long amount = 2500L;

        // Recent payment completed within the last 10 minutes
        insertPaymentWithTime(recentPaymentId, amount, sourceAccountId, destAccountId, "COMPLETED",
                Timestamp.from(Instant.now().minus(10, ChronoUnit.MINUTES)));
        insertLedgerTransaction(ledgerTxnId, recentPaymentId);
        insertLedgerEntry(ledgerTxnId, sourceAccountId, -amount, 90000L);
        insertLedgerEntry(ledgerTxnId, destAccountId, amount, 110000L);
        insertOutboxEvent("payment", recentPaymentId.toString(), "payment.completed");

        // Old payment completed 3 hours ago (outside 60m lookback) with missing ledger
        UUID oldPaymentId = UUID.randomUUID();
        insertPaymentWithTime(oldPaymentId, 5000L, sourceAccountId, destAccountId, "COMPLETED",
                Timestamp.from(Instant.now().minus(180, ChronoUnit.MINUTES)));

        ReconciliationReport report = lookbackReconciler.reconcile();

        assertNotNull(report);
        // Only 1 payment inside the 60 min window checked
        assertEquals(1, report.checkedCount());
        assertEquals(0, report.mismatchCount());
    }

    @Test
    @DisplayName("Should detect MISSING_LEDGER_TRANSACTION when payment is completed but no transaction exists")
    void testReconciliation_MissingLedgerTransaction() {
        UUID paymentId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        long amount = 1500L;

        insertPayment(paymentId, amount, sourceAccountId, destAccountId, "COMPLETED");
        insertOutboxEvent("payment", paymentId.toString(), "payment.completed");

        ReconciliationReport report = reconciliationService.reconcile();

        assertNotNull(report);
        assertEquals(1, report.checkedCount());
        assertEquals(1, report.mismatchCount());
        assertTrue(report.hasMismatches());
        assertEquals(MismatchType.MISSING_LEDGER_TRANSACTION, report.mismatches().get(0).mismatchType());
        assertEquals(paymentId, report.mismatches().get(0).paymentId());
    }

    @Test
    @DisplayName("Should detect EMPTY_LEDGER_ENTRIES when transaction row exists but has no entry rows")
    void testReconciliation_EmptyLedgerEntries() {
        UUID paymentId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        UUID ledgerTxnId = UUID.randomUUID();
        long amount = 2000L;

        insertPayment(paymentId, amount, sourceAccountId, destAccountId, "COMPLETED");
        insertLedgerTransaction(ledgerTxnId, paymentId);
        insertOutboxEvent("payment", paymentId.toString(), "payment.completed");

        ReconciliationReport report = reconciliationService.reconcile();

        assertNotNull(report);
        assertEquals(1, report.checkedCount());
        assertEquals(1, report.mismatchCount());
        assertEquals(MismatchType.EMPTY_LEDGER_ENTRIES, report.mismatches().get(0).mismatchType());
    }

    @Test
    @DisplayName("Should detect UNBALANCED_LEDGER_ENTRIES when sum of debits and credits != 0")
    void testReconciliation_UnbalancedLedgerEntries() {
        UUID paymentId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        UUID ledgerTxnId = UUID.randomUUID();
        long amount = 3000L;

        insertPayment(paymentId, amount, sourceAccountId, destAccountId, "COMPLETED");
        insertLedgerTransaction(ledgerTxnId, paymentId);
        // Unbalanced: -3000 and +2000 => sum = -1000
        insertLedgerEntry(ledgerTxnId, sourceAccountId, -3000L, 97000L);
        insertLedgerEntry(ledgerTxnId, destAccountId, 2000L, 102000L);
        insertOutboxEvent("payment", paymentId.toString(), "payment.completed");

        ReconciliationReport report = reconciliationService.reconcile();

        assertNotNull(report);
        assertEquals(1, report.checkedCount());
        assertTrue(report.hasMismatches());
        assertTrue(report.mismatches().stream().anyMatch(m -> m.mismatchType() == MismatchType.UNBALANCED_LEDGER_ENTRIES));
        assertTrue(report.mismatches().stream().anyMatch(m -> m.mismatchType() == MismatchType.CREDIT_AMOUNT_MISMATCH));
    }

    @Test
    @DisplayName("Should detect MISSING_OUTBOX_EVENT when completed payment has no outbox record")
    void testReconciliation_MissingOutboxEvent() {
        UUID paymentId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        UUID ledgerTxnId = UUID.randomUUID();
        long amount = 1000L;

        insertPayment(paymentId, amount, sourceAccountId, destAccountId, "COMPLETED");
        insertLedgerTransaction(ledgerTxnId, paymentId);
        insertLedgerEntry(ledgerTxnId, sourceAccountId, -amount, 99000L);
        insertLedgerEntry(ledgerTxnId, destAccountId, amount, 101000L);
        // Do NOT insert outbox event

        ReconciliationReport report = reconciliationService.reconcile();

        assertNotNull(report);
        assertEquals(1, report.checkedCount());
        assertEquals(1, report.mismatchCount());
        assertEquals(MismatchType.MISSING_OUTBOX_EVENT, report.mismatches().get(0).mismatchType());
    }

    @Test
    @DisplayName("Should detect DUPLICATE_LEDGER_TRANSACTION when payment has multiple ledger transactions")
    void testReconciliation_DuplicateLedgerTransactions() {
        UUID paymentId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        UUID txn1 = UUID.randomUUID();
        UUID txn2 = UUID.randomUUID();
        long amount = 1000L;

        insertPayment(paymentId, amount, sourceAccountId, destAccountId, "COMPLETED");
        insertLedgerTransaction(txn1, paymentId);
        insertLedgerEntry(txn1, sourceAccountId, -amount, 99000L);
        insertLedgerEntry(txn1, destAccountId, amount, 101000L);

        // Second transaction for the same payment
        insertLedgerTransaction(txn2, paymentId);
        insertLedgerEntry(txn2, sourceAccountId, -amount, 98000L);
        insertLedgerEntry(txn2, destAccountId, amount, 102000L);

        insertOutboxEvent("payment", paymentId.toString(), "payment.completed");

        ReconciliationReport report = reconciliationService.reconcile();

        assertNotNull(report);
        assertEquals(1, report.checkedCount());
        assertEquals(1, report.mismatchCount());
        assertEquals(MismatchType.DUPLICATE_LEDGER_TRANSACTION, report.mismatches().get(0).mismatchType());
        assertEquals(paymentId, report.mismatches().get(0).paymentId());
    }

    private void insertPayment(UUID id, long amount, UUID sourceAccountId, UUID destAccountId, String status) {
        jdbcTemplate.update(
                "INSERT INTO payments (id, amount, currency, source_account_id, dest_account_id, status) VALUES (?, ?, 'INR', ?, ?, ?)",
                id, amount, sourceAccountId, destAccountId, status
        );
    }

    private void insertPaymentWithTime(UUID id, long amount, UUID sourceAccountId, UUID destAccountId, String status, Timestamp completedAt) {
        jdbcTemplate.update(
                "INSERT INTO payments (id, amount, currency, source_account_id, dest_account_id, status, completed_at) VALUES (?, ?, 'INR', ?, ?, ?, ?)",
                id, amount, sourceAccountId, destAccountId, status, completedAt
        );
    }

    private void insertLedgerTransaction(UUID id, UUID paymentId) {
        jdbcTemplate.update(
                "INSERT INTO ledger_transactions (id, payment_id, idempotency_key) VALUES (?, ?, ?)",
                id, paymentId, UUID.randomUUID().toString()
        );
    }

    private void insertLedgerEntry(UUID txnId, UUID accountId, long amount, long balanceAfter) {
        jdbcTemplate.update(
                "INSERT INTO ledger_entries (transaction_id, account_id, amount, currency, balance_after) VALUES (?, ?, ?, 'INR', ?)",
                txnId, accountId, amount, balanceAfter
        );
    }

    private void insertOutboxEvent(String aggregateType, String aggregateId, String eventType) {
        jdbcTemplate.update(
                "INSERT INTO outbox_events (aggregate_type, aggregate_id, event_type, payload) VALUES (?, ?, ?, '{}')",
                aggregateType, aggregateId, eventType
        );
    }
}
