package com.payflow.payment.usecase;

import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.port.PaymentRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Background recovery service that scans for stalled/stranded sagas caused by JVM crashes,
 * network partitions, or unhandled failures, and resumes execution or completes compensation.
 */
@Service
public class SagaRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(SagaRecoveryService.class);
    private static final Duration DEFAULT_STUCK_THRESHOLD = Duration.ofSeconds(60);

    private static final Set<PaymentStatus> IN_FLIGHT_FORWARD_STATUSES = Set.of(
            PaymentStatus.CREATED,
            PaymentStatus.VALIDATING,
            PaymentStatus.HOLDING,
            PaymentStatus.DEBITING,
            PaymentStatus.CREDITING,
            PaymentStatus.CONFIRMING
    );

    private static final Set<PaymentStatus> IN_FLIGHT_COMPENSATION_STATUSES = Set.of(
            PaymentStatus.FAILED,
            PaymentStatus.COMPENSATING
    );

    private final PaymentRepository paymentRepository;
    private final SagaOrchestrator sagaOrchestrator;
    private final MeterRegistry meterRegistry;

    @Autowired
    public SagaRecoveryService(
            PaymentRepository paymentRepository,
            SagaOrchestrator sagaOrchestrator,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.sagaOrchestrator = Objects.requireNonNull(sagaOrchestrator, "sagaOrchestrator must not be null");
        this.meterRegistry = meterRegistry;
    }

    /**
     * Scheduled cron/poll task to periodically heal stuck sagas in the background.
     */
    @Scheduled(fixedDelayString = "${payflow.saga.recovery.interval-ms:30000}")
    public void scheduledRecovery() {
        try {
            int recovered = recoverStuckPayments(DEFAULT_STUCK_THRESHOLD);
            if (recovered > 0) {
                log.info("Saga recovery cycle recovered {} stuck payments", recovered);
            }
        } catch (Exception e) {
            log.error("Error during scheduled saga recovery cycle", e);
        }
    }

    /**
     * Finds and recovers all payments stalled in non-terminal states past the specified threshold.
     *
     * @param threshold age threshold for considering an in-flight payment stalled
     * @return count of processed/recovered payments
     */
    public int recoverStuckPayments(Duration threshold) {
        Duration effectiveThreshold = threshold != null ? threshold : DEFAULT_STUCK_THRESHOLD;
        Instant cutoff = Instant.now().minus(effectiveThreshold);

        Set<PaymentStatus> allNonTerminal = Set.of(
                PaymentStatus.CREATED,
                PaymentStatus.VALIDATING,
                PaymentStatus.HOLDING,
                PaymentStatus.DEBITING,
                PaymentStatus.CREDITING,
                PaymentStatus.CONFIRMING,
                PaymentStatus.FAILED,
                PaymentStatus.COMPENSATING
        );

        List<Payment> stuckPayments = paymentRepository.findStuckPayments(allNonTerminal, cutoff);
        if (stuckPayments == null || stuckPayments.isEmpty()) {
            return 0;
        }

        log.warn("Found {} stuck payment sagas older than {} to recover", stuckPayments.size(), effectiveThreshold);
        int recoveredCount = 0;

        for (Payment payment : stuckPayments) {
            try {
                if (IN_FLIGHT_COMPENSATION_STATUSES.contains(payment.getStatus())) {
                    log.info("Resuming compensation for stalled payment {} (status: {})", payment.getId(), payment.getStatus());
                    sagaOrchestrator.compensate(payment, 5);
                } else if (IN_FLIGHT_FORWARD_STATUSES.contains(payment.getStatus())) {
                    log.info("Resuming forward execution for stalled payment {} (status: {})", payment.getId(), payment.getStatus());
                    sagaOrchestrator.executePayment(payment);
                }
                recoveredCount++;
                incrementMetric("success");
            } catch (Exception ex) {
                log.error("Failed to recover stuck payment {}: {}", payment.getId(), ex.getMessage(), ex);
                incrementMetric("error");
            }
        }

        return recoveredCount;
    }

    private void incrementMetric(String result) {
        if (meterRegistry != null) {
            try {
                Counter.builder("payflow.saga.recovery.total")
                        .tag("result", result)
                        .register(meterRegistry)
                        .increment();
            } catch (Exception ignored) {
            }
        }
    }
}
