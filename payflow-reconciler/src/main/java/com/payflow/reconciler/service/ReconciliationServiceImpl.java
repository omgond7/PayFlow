package com.payflow.reconciler.service;

import com.payflow.reconciler.domain.MismatchType;
import com.payflow.reconciler.domain.ReconciliationMismatch;
import com.payflow.reconciler.domain.ReconciliationReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * High-performance JDBC-backed implementation of {@link ReconciliationService}.
 * Executes multi-table consistency audits across payments, ledger transactions, entries, and outbox tables.
 */
@Service
@SuppressWarnings("null")
public class ReconciliationServiceImpl implements ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationServiceImpl.class);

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
        this.lookbackMinutes = lookbackMinutes;
    }

    @Override
    public ReconciliationReport reconcile() {
        UUID runId = UUID.randomUUID();
        Instant startTime = Instant.now();
        log.info("Starting PayFlow reconciliation audit run: runId={}, lookbackMinutes={}, batchSize={}",
                runId, lookbackMinutes, batchSize);

        List<ReconciliationMismatch> mismatches = new ArrayList<>();
        long checkedCount = 0;

        try {
            // 1. Audit Completed Payments vs Ledger Transactions & Entries
            checkedCount = auditPaymentsVsLedger(mismatches);

            // 2. Audit Completed Payments vs Outbox Events
            auditPaymentsVsOutbox(mismatches);

        } catch (Exception e) {
            log.error("Fatal error during reconciliation run {}: {}", runId, e.getMessage(), e);
            throw new RuntimeException("Reconciliation audit failed", e);
        }

        long durationMs = Instant.now().toEpochMilli() - startTime.toEpochMilli();
        ReconciliationReport report = new ReconciliationReport(
                runId,
                startTime,
                checkedCount,
                mismatches.size(),
                Collections.unmodifiableList(mismatches),
                durationMs
        );

        lastReport.set(report);

        if (report.hasMismatches()) {
            log.warn("Reconciliation run {} finished with {} discrepancies out of {} payments checked in {} ms",
                    runId, report.mismatchCount(), report.checkedCount(), report.durationMs());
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

    private long auditPaymentsVsLedger(List<ReconciliationMismatch> mismatches) {
        String sql = """
            SELECT 
                p.id AS payment_id,
                p.amount AS payment_amount,
                p.currency AS payment_currency,
                p.source_account_id,
                p.dest_account_id,
                CAST(p.status AS VARCHAR) AS payment_status,
                lt.id AS ledger_txn_id,
                COUNT(le.id) AS entry_count,
                COALESCE(SUM(le.amount), 0) AS entry_sum,
                COALESCE(SUM(CASE WHEN le.account_id = p.source_account_id THEN le.amount ELSE 0 END), 0) AS debit_entry_amount,
                COALESCE(SUM(CASE WHEN le.account_id = p.dest_account_id THEN le.amount ELSE 0 END), 0) AS credit_entry_amount
            FROM payments p
            LEFT JOIN ledger_transactions lt ON lt.payment_id = p.id
            LEFT JOIN ledger_entries le ON le.transaction_id = lt.id
            WHERE CAST(p.status AS VARCHAR) = 'COMPLETED'
            GROUP BY p.id, p.amount, p.currency, p.source_account_id, p.dest_account_id, p.status, lt.id
            LIMIT ?
        """;

        List<Long> rows = jdbcTemplate.query(
                sql,
                ps -> ps.setInt(1, batchSize),
                (rs, rowNum) -> {
                    UUID paymentId = UUID.fromString(rs.getString("payment_id"));
                    long paymentAmount = rs.getLong("payment_amount");
                    String ledgerTxnIdStr = rs.getString("ledger_txn_id");
                    int entryCount = rs.getInt("entry_count");
                    long entrySum = rs.getLong("entry_sum");
                    long debitEntryAmount = rs.getLong("debit_entry_amount");
                    long creditEntryAmount = rs.getLong("credit_entry_amount");

                    if (ledgerTxnIdStr == null) {
                        mismatches.add(new ReconciliationMismatch(
                                paymentId,
                                MismatchType.MISSING_LEDGER_TRANSACTION,
                                "1 ledger_transactions row for payment " + paymentId,
                                "null",
                                "Completed payment has no corresponding ledger transaction"
                        ));
                        return 1L;
                    }

                    if (entryCount == 0) {
                        mismatches.add(new ReconciliationMismatch(
                                paymentId,
                                MismatchType.EMPTY_LEDGER_ENTRIES,
                                ">= 2 balanced double-entry legs",
                                "0 entries",
                                "Ledger transaction exists but contains zero entry records"
                        ));
                        return 1L;
                    }

                    if (entrySum != 0) {
                        mismatches.add(new ReconciliationMismatch(
                                paymentId,
                                MismatchType.UNBALANCED_LEDGER_ENTRIES,
                                "sum(amount) == 0",
                                "sum(amount) == " + entrySum,
                                "Double-entry balance invariant violated: total ledger entries sum is not zero"
                        ));
                    }

                    if (debitEntryAmount != -paymentAmount) {
                        mismatches.add(new ReconciliationMismatch(
                                paymentId,
                                MismatchType.DEBIT_AMOUNT_MISMATCH,
                                "-" + paymentAmount,
                                String.valueOf(debitEntryAmount),
                                "Source account debit entry does not match payment amount"
                        ));
                    }

                    if (creditEntryAmount != paymentAmount) {
                        mismatches.add(new ReconciliationMismatch(
                                paymentId,
                                MismatchType.CREDIT_AMOUNT_MISMATCH,
                                "+" + paymentAmount,
                                String.valueOf(creditEntryAmount),
                                "Destination account credit entry does not match payment amount"
                        ));
                    }
                    return 1L;
                }
        );
        return rows.size();
    }

    private void auditPaymentsVsOutbox(List<ReconciliationMismatch> mismatches) {
        String sql = """
            SELECT p.id AS payment_id
            FROM payments p
            WHERE CAST(p.status AS VARCHAR) = 'COMPLETED'
              AND NOT EXISTS (
                  SELECT 1 FROM outbox_events oe 
                  WHERE CAST(oe.aggregate_id AS VARCHAR) = CAST(p.id AS VARCHAR) 
                    AND oe.aggregate_type = 'payment'
              )
            LIMIT ?
        """;

        List<ReconciliationMismatch> outboxMismatches = jdbcTemplate.query(
                sql,
                ps -> ps.setInt(1, batchSize),
                (rs, rowNum) -> {
                    UUID paymentId = UUID.fromString(rs.getString("payment_id"));
                    return new ReconciliationMismatch(
                            paymentId,
                            MismatchType.MISSING_OUTBOX_EVENT,
                            "1 outbox event for payment " + paymentId,
                            "0 events",
                            "Completed payment is missing corresponding outbox domain event"
                    );
                }
        );
        mismatches.addAll(outboxMismatches);
    }
}
