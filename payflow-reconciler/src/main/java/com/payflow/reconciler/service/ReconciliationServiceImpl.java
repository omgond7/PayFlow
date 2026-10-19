package com.payflow.reconciler.service;

import com.payflow.reconciler.domain.MismatchType;
import com.payflow.reconciler.domain.ReconciliationException;
import com.payflow.reconciler.domain.ReconciliationMismatch;
import com.payflow.reconciler.domain.ReconciliationReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * High-performance JDBC-backed implementation of {@link ReconciliationService}.
 * Executes multi-table consistency audits across payments, ledger transactions, entries, and outbox tables
 * using keyset pagination, lookback time filtering, and OOM-safe discrepancy tracking.
 */
@Service
@SuppressWarnings("null")
public class ReconciliationServiceImpl implements ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationServiceImpl.class);
    private static final int MAX_STORED_MISMATCHES = 1000;

    private final JdbcTemplate jdbcTemplate;
    private final int batchSize;
    private final int lookbackMinutes;
    private final AtomicReference<ReconciliationReport> lastReport = new AtomicReference<>();

    @Autowired
    public ReconciliationServiceImpl(
            JdbcTemplate jdbcTemplate,
            @Value("${payflow.reconciliation.batch-size:1000}") int batchSize,
            @Value("${payflow.reconciliation.lookback-minutes:0}") int lookbackMinutes) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
        this.batchSize = batchSize > 0 ? batchSize : 1000;
        this.lookbackMinutes = Math.max(0, lookbackMinutes);
    }

    @Override
    public ReconciliationReport reconcile() {
        UUID runId = UUID.randomUUID();
        Instant startTime = Instant.now();
        log.info("Starting PayFlow reconciliation audit run: runId={}, lookbackMinutes={}, batchSize={}",
                runId, lookbackMinutes, batchSize);

        List<ReconciliationMismatch> mismatches = new ArrayList<>();
        AtomicLong totalMismatchCount = new AtomicLong(0);
        long checkedCount;

        try {
            Timestamp cutoffTimestamp = lookbackMinutes > 0
                    ? Timestamp.from(startTime.minus(Duration.ofMinutes(lookbackMinutes)))
                    : null;

            // 1. Audit Completed Payments vs Ledger Transactions & Entries with keyset pagination
            checkedCount = auditPaymentsVsLedger(mismatches, totalMismatchCount, cutoffTimestamp);

            // 2. Audit Completed Payments vs Outbox Events with keyset pagination
            auditPaymentsVsOutbox(mismatches, totalMismatchCount, cutoffTimestamp);

        } catch (DataAccessException e) {
            log.error("Database access failure during reconciliation run {}: {}", runId, e.getMessage(), e);
            throw new ReconciliationException("Reconciliation audit failed due to database error", e);
        } catch (Exception e) {
            log.error("Fatal unexpected error during reconciliation run {}: {}", runId, e.getMessage(), e);
            throw new ReconciliationException("Reconciliation audit encountered an unexpected fatal error", e);
        }

        long durationMs = Instant.now().toEpochMilli() - startTime.toEpochMilli();
        ReconciliationReport report = new ReconciliationReport(
                runId,
                startTime,
                checkedCount,
                totalMismatchCount.get(),
                Collections.unmodifiableList(mismatches),
                durationMs
        );

        lastReport.set(report);

        if (report.hasMismatches()) {
            log.warn("Reconciliation run {} finished with {} discrepancies out of {} payments checked in {} ms (stored sample count={})",
                    runId, report.mismatchCount(), report.checkedCount(), report.durationMs(), mismatches.size());
            for (ReconciliationMismatch mismatch : mismatches) {
                log.warn("Discrepancy detected: paymentId={}, type={}, expected='{}', actual='{}', message='{}'",
                        mismatch.paymentId(), mismatch.mismatchType(), mismatch.expectedValue(),
                        mismatch.actualValue(), mismatch.message());
            }
        } else {
            log.info("Reconciliation run {} completed successfully: 0 discrepancies across {} payments checked in {} ms",
                    runId, report.checkedCount(), report.durationMs());
        }

        return report;
    }

    @Override
    public ReconciliationReport getLastReport() {
        return lastReport.get();
    }

    private long auditPaymentsVsLedger(
            List<ReconciliationMismatch> mismatches,
            AtomicLong totalMismatchCount,
            Timestamp cutoffTimestamp) {

        long totalChecked = 0;
        UUID lastPaymentId = null;

        while (true) {
            StringBuilder sql = new StringBuilder("""
                SELECT 
                    p.id AS payment_id,
                    p.amount AS payment_amount,
                    p.currency AS payment_currency,
                    p.source_account_id,
                    p.dest_account_id,
                    p.status AS payment_status,
                    COUNT(DISTINCT lt.id) AS txn_count,
                    COUNT(le.id) AS entry_count,
                    COALESCE(SUM(le.amount), 0) AS entry_sum,
                    COALESCE(SUM(CASE WHEN le.account_id = p.source_account_id THEN le.amount ELSE 0 END), 0) AS debit_entry_amount,
                    COALESCE(SUM(CASE WHEN le.account_id = p.dest_account_id THEN le.amount ELSE 0 END), 0) AS credit_entry_amount
                FROM payments p
                LEFT JOIN ledger_transactions lt ON lt.payment_id = p.id
                LEFT JOIN ledger_entries le ON le.transaction_id = lt.id
                WHERE p.status = 'COMPLETED'
            """);

            List<Object> params = new ArrayList<>();

            if (cutoffTimestamp != null) {
                sql.append(" AND p.completed_at >= ?");
                params.add(cutoffTimestamp);
            }

            if (lastPaymentId != null) {
                sql.append(" AND p.id > ?");
                params.add(lastPaymentId);
            }

            sql.append(" GROUP BY p.id, p.amount, p.currency, p.source_account_id, p.dest_account_id, p.status");
            sql.append(" ORDER BY p.id ASC LIMIT ?");
            params.add(batchSize);

            List<UUID> batchPaymentIds = new ArrayList<>();

            jdbcTemplate.query(
                    sql.toString(),
                    ps -> {
                        for (int i = 0; i < params.size(); i++) {
                            ps.setObject(i + 1, params.get(i));
                        }
                    },
                    rs -> {
                        UUID paymentId = UUID.fromString(rs.getString("payment_id"));
                        batchPaymentIds.add(paymentId);

                        long paymentAmount = rs.getLong("payment_amount");
                        int txnCount = rs.getInt("txn_count");
                        int entryCount = rs.getInt("entry_count");
                        long entrySum = rs.getLong("entry_sum");
                        long debitEntryAmount = rs.getLong("debit_entry_amount");
                        long creditEntryAmount = rs.getLong("credit_entry_amount");

                        if (txnCount == 0) {
                            recordMismatch(mismatches, totalMismatchCount, new ReconciliationMismatch(
                                    paymentId,
                                    MismatchType.MISSING_LEDGER_TRANSACTION,
                                    "1 ledger_transactions row for payment " + paymentId,
                                    "0 transactions",
                                    "Completed payment has no corresponding ledger transaction"
                            ));
                            return;
                        }

                        if (txnCount > 1) {
                            recordMismatch(mismatches, totalMismatchCount, new ReconciliationMismatch(
                                    paymentId,
                                    MismatchType.DUPLICATE_LEDGER_TRANSACTION,
                                    "1 ledger_transactions row for payment " + paymentId,
                                    txnCount + " transactions",
                                    "Completed payment has duplicate ledger transactions"
                            ));
                            return;
                        }

                        if (entryCount == 0) {
                            recordMismatch(mismatches, totalMismatchCount, new ReconciliationMismatch(
                                    paymentId,
                                    MismatchType.EMPTY_LEDGER_ENTRIES,
                                    ">= 2 balanced double-entry legs",
                                    "0 entries",
                                    "Ledger transaction exists but contains zero entry records"
                            ));
                            return;
                        }

                        if (entrySum != 0) {
                            recordMismatch(mismatches, totalMismatchCount, new ReconciliationMismatch(
                                    paymentId,
                                    MismatchType.UNBALANCED_LEDGER_ENTRIES,
                                    "sum(amount) == 0",
                                    "sum(amount) == " + entrySum,
                                    "Double-entry balance invariant violated: total ledger entries sum is not zero"
                            ));
                        }

                        if (debitEntryAmount != -paymentAmount) {
                            recordMismatch(mismatches, totalMismatchCount, new ReconciliationMismatch(
                                    paymentId,
                                    MismatchType.DEBIT_AMOUNT_MISMATCH,
                                    "-" + paymentAmount,
                                    String.valueOf(debitEntryAmount),
                                    "Source account debit entry does not match payment amount"
                            ));
                        }

                        if (creditEntryAmount != paymentAmount) {
                            recordMismatch(mismatches, totalMismatchCount, new ReconciliationMismatch(
                                    paymentId,
                                    MismatchType.CREDIT_AMOUNT_MISMATCH,
                                    "+" + paymentAmount,
                                    String.valueOf(creditEntryAmount),
                                    "Destination account credit entry does not match payment amount"
                            ));
                        }
                    }
            );

            totalChecked += batchPaymentIds.size();

            if (batchPaymentIds.size() < batchSize) {
                break;
            }
            lastPaymentId = batchPaymentIds.get(batchPaymentIds.size() - 1);
        }

        return totalChecked;
    }

    private void auditPaymentsVsOutbox(
            List<ReconciliationMismatch> mismatches,
            AtomicLong totalMismatchCount,
            Timestamp cutoffTimestamp) {

        UUID lastPaymentId = null;

        while (true) {
            StringBuilder sql = new StringBuilder("""
                SELECT p.id AS payment_id
                FROM payments p
                WHERE p.status = 'COMPLETED'
                  AND NOT EXISTS (
                      SELECT 1 FROM outbox_events oe 
                      WHERE oe.aggregate_id = CAST(p.id AS VARCHAR) 
                        AND oe.aggregate_type = 'payment'
                  )
            """);

            List<Object> params = new ArrayList<>();

            if (cutoffTimestamp != null) {
                sql.append(" AND p.completed_at >= ?");
                params.add(cutoffTimestamp);
            }

            if (lastPaymentId != null) {
                sql.append(" AND p.id > ?");
                params.add(lastPaymentId);
            }

            sql.append(" ORDER BY p.id ASC LIMIT ?");
            params.add(batchSize);

            List<UUID> missingEventPaymentIds = new ArrayList<>();

            jdbcTemplate.query(
                    sql.toString(),
                    ps -> {
                        for (int i = 0; i < params.size(); i++) {
                            ps.setObject(i + 1, params.get(i));
                        }
                    },
                    rs -> {
                        UUID paymentId = UUID.fromString(rs.getString("payment_id"));
                        missingEventPaymentIds.add(paymentId);

                        recordMismatch(mismatches, totalMismatchCount, new ReconciliationMismatch(
                                paymentId,
                                MismatchType.MISSING_OUTBOX_EVENT,
                                "1 outbox event for payment " + paymentId,
                                "0 events",
                                "Completed payment is missing corresponding outbox domain event"
                        ));
                    }
            );

            if (missingEventPaymentIds.size() < batchSize) {
                break;
            }
            lastPaymentId = missingEventPaymentIds.get(missingEventPaymentIds.size() - 1);
        }
    }

    private void recordMismatch(
            List<ReconciliationMismatch> mismatches,
            AtomicLong totalMismatchCount,
            ReconciliationMismatch mismatch) {
        totalMismatchCount.incrementAndGet();
        if (mismatches.size() < MAX_STORED_MISMATCHES) {
            mismatches.add(mismatch);
        }
    }
}
