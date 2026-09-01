package com.payflow.reconciler.service;

import com.payflow.reconciler.domain.ReconciliationReport;

/**
 * Service interface for executing financial data consistency audits.
 */
public interface ReconciliationService {

    /**
     * Executes a full reconciliation audit comparing completed payments against double-entry ledger records.
     *
     * @return a {@link ReconciliationReport} summarizing total records checked and any detected discrepancies.
     */
    ReconciliationReport reconcile();

    /**
     * Returns the most recently completed reconciliation report, if available.
     *
     * @return the last {@link ReconciliationReport}, or null if no run has completed yet.
     */
    ReconciliationReport getLastReport();
}
