package com.payflow.payment.usecase;

import com.payflow.common.error.PayFlowException;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentEvent;
import com.payflow.payment.domain.PaymentStateMachineFactory;
import com.payflow.payment.domain.SagaDefinition;
import com.payflow.payment.domain.SagaStep;
import com.payflow.payment.domain.StepName;
import com.payflow.payment.domain.StepStatus;
import com.payflow.payment.port.AccountServicePort;
import com.payflow.payment.port.LedgerServicePort;
import com.payflow.payment.port.PaymentRepository;
import com.payflow.payment.port.SagaStepRepository;
import com.payflow.common.outbox.OutboxWriter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Core saga orchestrator coordinating distributed payment transactions across services.
 * Enforces a 6-step forward execution lifecycle (validate, hold, debit, credit, ledger, confirm), 30-second timeouts per step and compensation action,
 * exponential backoff compensation retries, DLQ outbox events on permanent failures,
 * state machine transition management, and telemetry.
 */
@Service
@SuppressWarnings("null")
public class SagaOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(SagaOrchestrator.class);
    private static final long STEP_TIMEOUT_SECONDS = 30L;
    private static final int MAX_COMPENSATION_RETRIES = 3;
    private static final long INITIAL_COMPENSATION_BACKOFF_MS = 100L;
    private static final Set<StepName> COMPENSABLE_STEPS = EnumSet.of(StepName.LEDGER, StepName.CREDIT, StepName.DEBIT, StepName.HOLD);
    private static final String EVENT_PAYMENT_COMPLETED = "payment.completed";
    private static final String EVENT_PAYMENT_COMPENSATED = "payment.compensated";

    private final PaymentRepository paymentRepository;
    private final SagaStepRepository sagaStepRepository;
    private final AccountServicePort accountServicePort;
    private final LedgerServicePort ledgerServicePort;
    private final PaymentStateMachineFactory stateMachineFactory;
    private final MeterRegistry meterRegistry;
    private final OutboxWriter outboxWriter;
    private final TransactionTemplate transactionTemplate;
    private final ExecutorService sagaExecutor;

    public SagaOrchestrator(
            PaymentRepository paymentRepository,
            SagaStepRepository sagaStepRepository,
            AccountServicePort accountServicePort,
            LedgerServicePort ledgerServicePort,
            PaymentStateMachineFactory stateMachineFactory,
            MeterRegistry meterRegistry) {
        this(paymentRepository, sagaStepRepository, accountServicePort, ledgerServicePort, stateMachineFactory, meterRegistry, null, null);
    }

    public SagaOrchestrator(
            PaymentRepository paymentRepository,
            SagaStepRepository sagaStepRepository,
            AccountServicePort accountServicePort,
            LedgerServicePort ledgerServicePort,
            PaymentStateMachineFactory stateMachineFactory,
            MeterRegistry meterRegistry,
            OutboxWriter outboxWriter) {
        this(paymentRepository, sagaStepRepository, accountServicePort, ledgerServicePort, stateMachineFactory, meterRegistry, outboxWriter, null);
    }

    @Autowired
    public SagaOrchestrator(
            PaymentRepository paymentRepository,
            SagaStepRepository sagaStepRepository,
            AccountServicePort accountServicePort,
            LedgerServicePort ledgerServicePort,
            PaymentStateMachineFactory stateMachineFactory,
            @Autowired(required = false) MeterRegistry meterRegistry,
            @Autowired(required = false) OutboxWriter outboxWriter,
            @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.sagaStepRepository = Objects.requireNonNull(sagaStepRepository, "sagaStepRepository must not be null");
        this.accountServicePort = Objects.requireNonNull(accountServicePort, "accountServicePort must not be null");
        this.ledgerServicePort = Objects.requireNonNull(ledgerServicePort, "ledgerServicePort must not be null");
        this.stateMachineFactory = Objects.requireNonNull(stateMachineFactory, "stateMachineFactory must not be null");
        this.meterRegistry = meterRegistry;
        this.outboxWriter = outboxWriter;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
        this.sagaExecutor = Executors.newVirtualThreadPerTaskExecutor();
    }


    /**
     * Executes the 6 forward saga steps for a payment in strict sequence.
     * If any step fails or times out, triggers reverse compensation.
     * Skips already completed steps if recovering from partial execution.
     *
     * @param payment the Payment domain entity to process
     * @return the resulting Payment entity in either COMPLETED or COMPENSATED/FAILED state
     */
    public Payment executePayment(Payment payment) {
        Objects.requireNonNull(payment, "payment must not be null");
        log.info("Starting saga execution for payment {}", payment.getId());

        stateMachineFactory.build(payment);
        List<SagaStep> steps = initializeOrLoadSteps(payment);

        for (SagaStep step : steps) {
            if (step.getStatus() == StepStatus.COMPLETED) {
                log.info("Saga step {} already COMPLETED for payment {}, skipping", step.getStepName(), payment.getId());
                continue;
            }

            long startTime = System.currentTimeMillis();
            try {
                executeStep(payment, step);
                long duration = System.currentTimeMillis() - startTime;
                recordMetric(step.getStepName().name(), "success", duration);
            } catch (Exception ex) {
                long duration = System.currentTimeMillis() - startTime;
                String errorMsg = ex instanceof TimeoutException
                        ? "Step timed out after " + STEP_TIMEOUT_SECONDS + " seconds"
                        : (ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage());

                log.error("Saga step {} failed for payment {}: {}", step.getStepName(), payment.getId(), errorMsg, ex);
                recordMetric(step.getStepName().name(), ex instanceof TimeoutException ? "timeout" : "failure", duration);

                step.fail(errorMsg);
                saveStep(step);

                payment.sendEvent(PaymentEvent.FAIL);
                payment.setErrorMessage(errorMsg);
                Payment savedFail = paymentRepository.save(payment);
                if (savedFail != null) payment.setVersion(savedFail.getVersion());

                return compensate(payment, step.getStepOrder());
            }
        }

        log.info("Saga execution completed successfully for payment {}", payment.getId());
        return payment;
    }

    /**
     * Executes compensating actions for completed steps in reverse order (Ledger -> Credit -> Debit -> Hold).
     *
     * @param payment          the Payment domain entity
     * @param failedStepOrder  the order of the step that failed
     * @return updated Payment entity in COMPENSATED state
     */
    public Payment compensate(Payment payment, int failedStepOrder) {
        log.warn("Initiating compensation for payment {} from failed step order {}", payment.getId(), failedStepOrder);

        if (payment.getStateMachine() == null) {
            stateMachineFactory.build(payment);
        }

        payment.sendEvent(PaymentEvent.START_COMPENSATION);
        Payment savedStart = paymentRepository.save(payment);
        if (savedStart != null) payment.setVersion(savedStart.getVersion());

        List<SagaStep> allSteps = sagaStepRepository.findByPaymentId(payment.getId());
        List<SagaStep> compensableSteps = allSteps.stream()
                .filter(s -> s.getStatus() == StepStatus.COMPLETED && s.getStepOrder() < failedStepOrder)
                .filter(s -> COMPENSABLE_STEPS.contains(s.getStepName()))
                .sorted(Comparator.comparingInt(SagaStep::getStepOrder).reversed())
                .toList();

        boolean anyCompensationFailed = false;
        StringBuilder failedDetails = new StringBuilder();

        for (SagaStep step : compensableSteps) {
            long startTime = System.currentTimeMillis();
            step.startCompensation();
            saveStep(step);

            boolean stepCompensated = false;
            Exception lastEx = null;

            for (int attempt = 1; attempt <= MAX_COMPENSATION_RETRIES; attempt++) {
                try {
                    executeCompensationActionWithTimeout(payment, step);
                    stepCompensated = true;
                    break;
                } catch (Exception ex) {
                    lastEx = ex;
                    log.warn("Compensation attempt {}/{} failed for step {} payment {}: {}",
                            attempt, MAX_COMPENSATION_RETRIES, step.getStepName(), payment.getId(), ex.getMessage());
                    if (attempt < MAX_COMPENSATION_RETRIES) {
                        try {
                            Thread.sleep(INITIAL_COMPENSATION_BACKOFF_MS * (1L << (attempt - 1)));
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
            }

            long duration = System.currentTimeMillis() - startTime;
            if (stepCompensated) {
                step.completeCompensation();
                saveStep(step);
                recordMetric(step.getStepName().name(), "compensated", duration);
                log.info("Compensated step {} for payment {}", step.getStepName(), payment.getId());
            } else {
                anyCompensationFailed = true;
                String errorMsg = "Compensation failed after " + MAX_COMPENSATION_RETRIES + " attempts for step " +
                        step.getStepName() + ": " + (lastEx != null && lastEx.getCause() != null ? lastEx.getCause().getMessage() : (lastEx != null ? lastEx.getMessage() : "unknown"));
                log.error("CRITICAL FINANCIAL INCONSISTENCY: {}", errorMsg, lastEx);
                recordMetric(step.getStepName().name(), "compensation_failed_exhausted", duration);
                step.fail(errorMsg);
                saveStep(step);

                if (!failedDetails.isEmpty()) failedDetails.append("; ");
                failedDetails.append(step.getStepName()).append(": ").append(errorMsg);

                publishDlqEvent(payment, step, errorMsg);
            }
        }

        if (anyCompensationFailed) {
            String critMsg = "CRITICAL: Incomplete compensation. Manual intervention required. " + failedDetails;
            payment.setErrorMessage(critMsg);
            log.error("Payment {} ended with incomplete compensation: {}", payment.getId(), critMsg);
        }

        payment.sendEvent(PaymentEvent.COMPENSATED);
        payment.setCompletedAt(Instant.now());
        Payment savedPayment = saveTerminalPayment(payment, EVENT_PAYMENT_COMPENSATED);

        log.warn("Payment {} compensation workflow finished with status {}", savedPayment.getId(), savedPayment.getStatus());
        return savedPayment;
    }

    private void publishDlqEvent(Payment payment, SagaStep step, String errorMsg) {
        if (outboxWriter != null) {
            try {
                Map<String, Object> dlqPayload = Map.of(
                        "paymentId", payment.getId().toString(),
                        "idempotencyKey", payment.getIdempotencyKey(),
                        "failedStep", step.getStepName().name(),
                        "stepOrder", step.getStepOrder(),
                        "amount", payment.getAmount(),
                        "currency", payment.getCurrency(),
                        "sourceAccountId", payment.getSourceAccountId().toString(),
                        "destAccountId", payment.getDestAccountId().toString(),
                        "errorMessage", errorMsg,
                        "timestamp", Instant.now().toString()
                );
                outboxWriter.insertEvent("payment", payment.getId().toString(), "saga.compensation.failed", dlqPayload);
                log.info("Published DLQ outbox event for failed compensation on payment {}", payment.getId());
            } catch (Exception ex) {
                log.error("Failed to publish DLQ outbox event for payment {}: {}", payment.getId(), ex.getMessage(), ex);
            }
        }
    }


    // --- Private Step Execution Methods ---

    private void executeStep(Payment payment, SagaStep step) throws Exception {
        step.start();
        saveStep(step);

        switch (step.getStepName()) {
            case VALIDATE -> {
                payment.sendEvent(PaymentEvent.VALIDATE);
                runWithTimeout(() -> validatePayment(payment));
                payment.sendEvent(PaymentEvent.PASS_VALIDATION);
                step.complete();
                saveStep(step);
                Payment saved = paymentRepository.save(payment);
                if (saved != null) payment.setVersion(saved.getVersion());
            }
            case HOLD -> {
                runWithTimeout(() -> {
                    accountServicePort.holdFunds(
                            payment.getSourceAccountId(),
                            payment.getId(),
                            payment.getAmount(),
                            payment.getCurrency()
                    );
                    return null;
                });
                payment.sendEvent(PaymentEvent.HOLD_FUNDS);
                step.complete();
                saveStep(step);
                Payment saved = paymentRepository.save(payment);
                if (saved != null) payment.setVersion(saved.getVersion());
            }
            case DEBIT -> {
                runWithTimeout(() -> {
                    accountServicePort.debitAccount(
                            payment.getSourceAccountId(),
                            payment.getId(),
                            payment.getAmount(),
                            payment.getCurrency()
                    );
                    return null;
                });
                payment.sendEvent(PaymentEvent.DEBIT);
                step.complete();
                saveStep(step);
                Payment saved = paymentRepository.save(payment);
                if (saved != null) payment.setVersion(saved.getVersion());
            }
            case CREDIT -> {
                runWithTimeout(() -> {
                    accountServicePort.creditAccount(
                            payment.getDestAccountId(),
                            payment.getId(),
                            payment.getAmount(),
                            payment.getCurrency()
                    );
                    return null;
                });
                // No state machine event: the payment stays in CREDITING until the ledger post succeeds.
                step.complete();
                saveStep(step);
            }
            case LEDGER -> {
                runWithTimeout(() -> {
                    ledgerServicePort.postTransaction(
                            payment.getId(),
                            payment.getSourceAccountId(),
                            payment.getDestAccountId(),
                            payment.getAmount(),
                            payment.getCurrency(),
                            payment.getIdempotencyKey()
                    );
                    return null;
                });
                payment.sendEvent(PaymentEvent.CREDIT);
                step.complete();
                saveStep(step);
                Payment saved = paymentRepository.save(payment);
                if (saved != null) payment.setVersion(saved.getVersion());
            }
            case CONFIRM -> {
                payment.sendEvent(PaymentEvent.CONFIRM);
                step.complete();
                saveStep(step);
                payment.setCompletedAt(Instant.now());
                saveTerminalPayment(payment, EVENT_PAYMENT_COMPLETED);
            }
        }
    }

    /**
     * Persists the payment's terminal state and its {@code payment.completed} / {@code payment.compensated}
     * outbox event in one transaction, so the event exists if and only if the status change committed.
     */
    private Payment saveTerminalPayment(Payment payment, String eventType) {
        Payment[] saved = new Payment[1];
        inTransaction(() -> {
            saved[0] = paymentRepository.save(payment);
            publishPaymentEvent(payment, eventType);
        });
        // The version is only bumped when the transaction flushes, so read it after the commit
        if (saved[0] != null) payment.setVersion(saved[0].getVersion());
        return saved[0] != null ? saved[0] : payment;
    }

    private void inTransaction(Runnable work) {
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> work.run());
        } else {
            work.run();
        }
    }

    private void publishPaymentEvent(Payment payment, String eventType) {
        if (outboxWriter == null) {
            return;
        }
        Map<String, Object> eventPayload = new LinkedHashMap<>();
        eventPayload.put("eventType", eventType);
        eventPayload.put("paymentId", payment.getId().toString());
        eventPayload.put("idempotencyKey", payment.getIdempotencyKey());
        eventPayload.put("sourceAccountId", payment.getSourceAccountId().toString());
        eventPayload.put("destAccountId", payment.getDestAccountId().toString());
        eventPayload.put("amount", payment.getAmount());
        eventPayload.put("currency", payment.getCurrency());
        eventPayload.put("status", payment.getStatus().name());
        if (payment.getErrorMessage() != null && !payment.getErrorMessage().isBlank()) {
            eventPayload.put("errorMessage", payment.getErrorMessage());
        }
        eventPayload.put("occurredAt", Instant.now().toString());
        outboxWriter.insertEvent("payment", payment.getId().toString(), eventType, eventPayload);
    }

    private void saveStep(SagaStep step) {
        SagaStep saved = sagaStepRepository.save(step);
        if (saved != null) {
            step.setId(saved.getId());
            step.setVersion(saved.getVersion());
        }
    }

    private void executeCompensationActionWithTimeout(Payment payment, SagaStep step) throws Exception {
        runWithTimeout(() -> {
            switch (step.getStepName()) {
                case LEDGER -> ledgerServicePort.reverseTransaction(payment.getId(), payment.getIdempotencyKey());
                case CREDIT -> accountServicePort.reverseCredit(payment.getDestAccountId(), payment.getId());
                case DEBIT -> accountServicePort.reverseDebit(payment.getSourceAccountId(), payment.getId());
                case HOLD -> accountServicePort.releaseFunds(payment.getSourceAccountId(), payment.getId());
                default -> {}
            }
            return null;
        });
    }

    private Void validatePayment(Payment payment) {
        if (payment.getAmount() <= 0) {
            throw PayFlowException.validation("Payment amount must be strictly positive: " + payment.getAmount());
        }
        if (payment.getSourceAccountId() == null) {
            throw PayFlowException.validation("sourceAccountId must not be null");
        }
        if (payment.getDestAccountId() == null) {
            throw PayFlowException.validation("destAccountId must not be null");
        }
        if (payment.getSourceAccountId().equals(payment.getDestAccountId())) {
            throw PayFlowException.validation("sourceAccountId and destAccountId must not be identical");
        }
        if (payment.getCurrency() == null || payment.getCurrency().trim().length() != 3) {
            throw PayFlowException.validation("currency must be a valid 3-character ISO currency code");
        }
        return null;
    }

    private <T> T runWithTimeout(Callable<T> callable) throws Exception {
        CompletableFuture<T> future = CompletableFuture.supplyAsync(() -> {
            try {
                return callable.call();
            } catch (Exception e) {
                if (e instanceof RuntimeException re) {
                    throw re;
                }
                throw new RuntimeException(e);
            }
        }, sagaExecutor);

        try {
            return future.orTimeout(STEP_TIMEOUT_SECONDS, TimeUnit.SECONDS).get();
        } catch (ExecutionException ee) {
            Throwable cause = ee.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            if (cause instanceof Exception ex) {
                throw ex;
            }
            throw new RuntimeException(cause);
        }
    }

    private List<SagaStep> initializeOrLoadSteps(Payment payment) {
        List<SagaStep> existing = sagaStepRepository.findByPaymentId(payment.getId());
        if (existing != null && !existing.isEmpty()) {
            List<SagaStep> sorted = new ArrayList<>(existing);
            sorted.sort(Comparator.comparingInt(SagaStep::getStepOrder));
            return sorted;
        }

        List<SagaStep> newSteps = SagaDefinition.defaultDefinition().getSteps().stream()
                .map(def -> new SagaStep(payment.getId(), def.name(), def.order()))
                .toList();
        sagaStepRepository.createSteps(payment.getId(), newSteps);
        List<SagaStep> loaded = sagaStepRepository.findByPaymentId(payment.getId());
        if (loaded == null || loaded.isEmpty()) {
            return newSteps;
        }
        List<SagaStep> sorted = new ArrayList<>(loaded);
        sorted.sort(Comparator.comparingInt(SagaStep::getStepOrder));
        return sorted;
    }

    private void recordMetric(String stepName, String outcome, long durationMs) {
        if (meterRegistry != null) {
            try {
                Timer.builder("payflow.saga.step.duration")
                        .tag("step", stepName)
                        .tag("status", outcome)
                        .register(meterRegistry)
                        .record(Duration.ofMillis(durationMs));
            } catch (Exception ignored) {
                // Metric recording failure should not impact critical financial flow
            }
        }
    }

    @PreDestroy
    public void destroy() {
        if (sagaExecutor != null && !sagaExecutor.isShutdown()) {
            log.info("Shutting down SagaOrchestrator dedicated thread pool");
            sagaExecutor.shutdown();
            try {
                if (!sagaExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                    sagaExecutor.shutdownNow();
                }
            } catch (InterruptedException e) {
                sagaExecutor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }
}

