package com.payflow.reconciler.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Summary record generated upon completion of a reconciliation run.
 */
public record ReconciliationReport(
        UUID runId,
        Instant runAt,
        long checkedCount,
        long mismatchCount,
        List<ReconciliationMismatch> mismatches,
        long durationMs
) {
    public boolean hasMismatches() {
        return mismatchCount > 0;
    }
}
