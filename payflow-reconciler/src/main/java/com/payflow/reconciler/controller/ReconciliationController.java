package com.payflow.reconciler.controller;

import com.payflow.reconciler.domain.ReconciliationReport;
import com.payflow.reconciler.service.ReconciliationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * REST controller exposing endpoints to manually invoke reconciliation and query audit status.
 */
@RestController
@RequestMapping("/api/v1/reconciliation")
public class ReconciliationController {

    private final ReconciliationService reconciliationService;

    @Autowired
    public ReconciliationController(ReconciliationService reconciliationService) {
        this.reconciliationService = Objects.requireNonNull(reconciliationService, "reconciliationService must not be null");
    }

    /**
     * Manually triggers an immediate reconciliation run.
     *
     * @return the resulting {@link ReconciliationReport}
     */
    @PostMapping("/run")
    public ResponseEntity<ReconciliationReport> triggerReconciliation() {
        ReconciliationReport report = reconciliationService.reconcile();
        return ResponseEntity.ok(report);
    }

    /**
     * Returns the most recently completed reconciliation report.
     *
     * @return the last {@link ReconciliationReport} or 204 No Content if none has run yet
     */
    @GetMapping("/last-report")
    public ResponseEntity<ReconciliationReport> getLastReport() {
        ReconciliationReport report = reconciliationService.getLastReport();
        if (report == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(report);
    }
}
