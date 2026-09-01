package com.payflow.reconciler.job;

import com.payflow.reconciler.domain.MismatchType;
import com.payflow.reconciler.domain.ReconciliationMismatch;
import com.payflow.reconciler.domain.ReconciliationReport;
import com.payflow.reconciler.service.ReconciliationService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class ReconciliationJobTest {

    @Mock
    private ReconciliationService reconciliationService;

    private MeterRegistry meterRegistry;
    private ReconciliationJob reconciliationJob;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        reconciliationJob = new ReconciliationJob(reconciliationService, meterRegistry);
    }

    @Test
    @DisplayName("Should update Micrometer metrics when reconciliation finishes cleanly without mismatches")
    void testRunReconciliation_Success_NoMismatches() {
        UUID runId = UUID.randomUUID();
        ReconciliationReport report = new ReconciliationReport(
                runId,
                Instant.now(),
                50L,
                0L,
                List.of(),
                120L
        );
        when(reconciliationService.reconcile()).thenReturn(report);

        reconciliationJob.runReconciliation();

        verify(reconciliationService).reconcile();
        assertEquals(0, reconciliationJob.getCurrentMismatchCount());
        assertEquals(0.0, meterRegistry.get("payflow.reconciliation.mismatch.count").gauge().value());
        assertEquals(50.0, meterRegistry.get("payflow.reconciliation.checked.total").counter().count());
        assertEquals(0.0, meterRegistry.get("payflow.reconciliation.mismatch.total").counter().count());
        assertEquals(1.0, meterRegistry.get("payflow.reconciliation.runs.total").tag("status", "success").counter().count());
    }

    @Test
    @DisplayName("Should update Micrometer metrics and gauge when mismatches are detected")
    void testRunReconciliation_Success_WithMismatches() {
        UUID runId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        ReconciliationMismatch mismatch = new ReconciliationMismatch(
                paymentId,
                MismatchType.MISSING_LEDGER_TRANSACTION,
                "1 transaction",
                "null",
                "Missing ledger transaction"
        );
        ReconciliationReport report = new ReconciliationReport(
                runId,
                Instant.now(),
                100L,
                1L,
                List.of(mismatch),
                250L
        );
        when(reconciliationService.reconcile()).thenReturn(report);

        reconciliationJob.runReconciliation();

        verify(reconciliationService).reconcile();
        assertEquals(1, reconciliationJob.getCurrentMismatchCount());
        assertEquals(1.0, meterRegistry.get("payflow.reconciliation.mismatch.count").gauge().value());
        assertEquals(100.0, meterRegistry.get("payflow.reconciliation.checked.total").counter().count());
        assertEquals(1.0, meterRegistry.get("payflow.reconciliation.mismatch.total").counter().count());
        assertEquals(1.0, meterRegistry.get("payflow.reconciliation.runs.total").tag("status", "success").counter().count());
    }

    @Test
    @DisplayName("Should skip overlapping runs when previous execution is still running")
    void testRunReconciliation_SkipOverlappingRuns() throws Exception {
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(1);

        when(reconciliationService.reconcile()).thenAnswer(invocation -> {
            startLatch.countDown();
            finishLatch.await(2, TimeUnit.SECONDS);
            return new ReconciliationReport(UUID.randomUUID(), Instant.now(), 10, 0, List.of(), 100);
        });

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            executor.submit(() -> reconciliationJob.runReconciliation());
            startLatch.await(1, TimeUnit.SECONDS);

            // Trigger second concurrent run while the first is blocked
            reconciliationJob.runReconciliation();

            finishLatch.countDown();
            executor.shutdown();
            executor.awaitTermination(1, TimeUnit.SECONDS);

            assertEquals(1.0, meterRegistry.get("payflow.reconciliation.runs.total").tag("status", "skipped").counter().count());
        } finally {
            finishLatch.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Should handle unexpected exceptions gracefully and increment failure counter")
    void testRunReconciliation_Failure_HandledGracefully() {
        when(reconciliationService.reconcile()).thenThrow(new RuntimeException("Database connection timeout"));

        reconciliationJob.runReconciliation();

        verify(reconciliationService).reconcile();
        assertEquals(1.0, meterRegistry.get("payflow.reconciliation.runs.total").tag("status", "failure").counter().count());
    }
}
