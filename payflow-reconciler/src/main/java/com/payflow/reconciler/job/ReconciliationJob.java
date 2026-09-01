package com.payflow.reconciler.job;

import com.payflow.reconciler.domain.ReconciliationReport;
import com.payflow.reconciler.service.ReconciliationService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Scheduled worker job that periodically triggers financial data consistency audits
 * and updates Micrometer metrics for Prometheus monitoring and alerting.
 * Uses lock guard to prevent overlapping executions on slow runs.
 */
@Component
@SuppressWarnings("null")
public class ReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationJob.class);

    private final ReconciliationService reconciliationService;
    private final MeterRegistry meterRegistry;
    private final AtomicBoolean isRunning = new AtomicBoolean(false);

    private final AtomicInteger currentMismatchGauge;
    private final Counter checkedPaymentsCounter;
    private final Counter mismatchDiscrepanciesCounter;
    private final Counter successfulRunsCounter;
    private final Counter failedRunsCounter;
    private final Counter skippedRunsCounter;
    private final Timer reconciliationTimer;

    @Autowired
    public ReconciliationJob(ReconciliationService reconciliationService, MeterRegistry meterRegistry) {
        this.reconciliationService = Objects.requireNonNull(reconciliationService, "reconciliationService must not be null");
        this.meterRegistry = Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");

        this.currentMismatchGauge = new AtomicInteger(0);
        this.meterRegistry.gauge("payflow.reconciliation.mismatch.count", currentMismatchGauge);

        this.checkedPaymentsCounter = Counter.builder("payflow.reconciliation.checked.total")
                .description("Total number of completed payments audited during reconciliation")
                .register(meterRegistry);

        this.mismatchDiscrepanciesCounter = Counter.builder("payflow.reconciliation.mismatch.total")
                .description("Cumulative count of financial discrepancies detected across all runs")
                .register(meterRegistry);

        this.successfulRunsCounter = Counter.builder("payflow.reconciliation.runs.total")
                .tag("status", "success")
                .description("Total number of successful reconciliation audit executions")
                .register(meterRegistry);

        this.failedRunsCounter = Counter.builder("payflow.reconciliation.runs.total")
                .tag("status", "failure")
                .description("Total number of failed reconciliation audit executions")
                .register(meterRegistry);

        this.skippedRunsCounter = Counter.builder("payflow.reconciliation.runs.total")
                .tag("status", "skipped")
                .description("Total number of skipped reconciliation audit executions due to concurrency")
                .register(meterRegistry);

        this.reconciliationTimer = Timer.builder("payflow.reconciliation.duration")
                .description("Execution duration of reconciliation audit runs")
                .register(meterRegistry);
    }

    /**
     * Periodically scheduled task executing every 5 minutes by default.
     */
    @Scheduled(cron = "${payflow.reconciliation.cron:0 */5 * * * *}")
    public void runReconciliation() {
        if (!isRunning.compareAndSet(false, true)) {
            skippedRunsCounter.increment();
            log.warn("Previous reconciliation cycle is still executing. Skipping scheduled trigger.");
            return;
        }

        log.info("Scheduled reconciliation trigger fired. Initiating audit cycle...");
        try {
            ReconciliationReport report = reconciliationTimer.recordCallable(reconciliationService::reconcile);

            if (report != null) {
                currentMismatchGauge.set((int) report.mismatchCount());
                checkedPaymentsCounter.increment(report.checkedCount());
                mismatchDiscrepanciesCounter.increment(report.mismatchCount());
                successfulRunsCounter.increment();

                if (report.hasMismatches()) {
                    log.warn("ALERT: Reconciliation found {} data discrepancies (runId={})",
                            report.mismatchCount(), report.runId());
                } else {
                    log.info("Reconciliation healthy: all {} payments matched ledger invariants (runId={})",
                            report.checkedCount(), report.runId());
                }
            }
        } catch (Exception e) {
            failedRunsCounter.increment();
            log.error("Reconciliation cycle execution failed with error: {}", e.getMessage(), e);
        } finally {
            isRunning.set(false);
        }
    }

    public int getCurrentMismatchCount() {
        return currentMismatchGauge.get();
    }
}
