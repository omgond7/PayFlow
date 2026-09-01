package com.payflow.payment.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Objects;

/**
 * Task 53: Background Scheduled Job finding payments stuck in non-terminal states.
 * Runs periodically (default every 60s) to discover orphaned or interrupted sagas
 * with updatedAt older than the configured threshold (default 5 minutes) and
 * drives them forward to completion or executes compensation.
 */
@Component
public class SagaRecoveryJob {

    private static final Logger log = LoggerFactory.getLogger(SagaRecoveryJob.class);
    public static final Duration DEFAULT_STUCK_THRESHOLD = Duration.ofMinutes(5);

    private final SagaRecoveryService sagaRecoveryService;
    private final Duration stuckThreshold;
    private final java.util.concurrent.atomic.AtomicBoolean running = new java.util.concurrent.atomic.AtomicBoolean(false);

    @Autowired
    public SagaRecoveryJob(
            SagaRecoveryService sagaRecoveryService,
            @Value("${payflow.saga.recovery.stuck-threshold-minutes:5}") long stuckThresholdMinutes) {
        this.sagaRecoveryService = Objects.requireNonNull(sagaRecoveryService, "sagaRecoveryService must not be null");
        this.stuckThreshold = Duration.ofMinutes(stuckThresholdMinutes);
    }

    public SagaRecoveryJob(SagaRecoveryService sagaRecoveryService) {
        this(sagaRecoveryService, 5);
    }

    /**
     * Scheduled job execution every 60 seconds (default).
     * Protected against overlapping executions with atomic lock.
     *
     * @return the number of recovered payments in this cycle
     */
    @Scheduled(fixedDelayString = "${payflow.saga.recovery.interval-ms:60000}")
    public int runRecovery() {
        if (!running.compareAndSet(false, true)) {
            log.warn("Previous SagaRecoveryJob execution is still in progress. Skipping this cycle.");
            return 0;
        }
        log.debug("Executing scheduled SagaRecoveryJob with stuck threshold: {}", stuckThreshold);
        try {
            int recovered = sagaRecoveryService.recoverStuckPayments(stuckThreshold);
            if (recovered > 0) {
                log.info("SagaRecoveryJob successfully recovered {} stuck payments", recovered);
            }
            return recovered;
        } catch (Exception ex) {
            log.error("Error occurred during SagaRecoveryJob execution", ex);
            return 0;
        } finally {
            running.set(false);
        }
    }

    public Duration getStuckThreshold() {
        return stuckThreshold;
    }
}
