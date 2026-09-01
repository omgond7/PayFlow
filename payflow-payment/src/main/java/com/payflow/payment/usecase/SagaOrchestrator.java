package com.payflow.payment.usecase;

import com.payflow.common.error.PayFlowException;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentEvent;
import com.payflow.payment.domain.PaymentStateMachineFactory;
import com.payflow.payment.domain.SagaStep;
import com.payflow.payment.domain.StepName;
import com.payflow.payment.domain.StepStatus;
import com.payflow.payment.port.AccountServicePort;
import com.payflow.payment.port.LedgerServicePort;
import com.payflow.payment.port.PaymentRepository;
import com.payflow.payment.port.SagaStepRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
 * Enforces a 5-step forward execution lifecycle, 30-second timeouts per step and compensation action,
 * reverse compensation on failures, state machine transition management, and telemetry.
 */
@Service
@SuppressWarnings("null")
public class SagaOrchestrator implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(SagaOrchestrator.class);
    private static final long STEP_TIMEOUT_SECONDS = 30L;

    private final PaymentRepository paymentRepository;
    private final SagaStepRepository sagaStepRepository;
    private final AccountServicePort accountServicePort;
    private final LedgerServicePort ledgerServicePort;
    private final PaymentStateMachineFactory stateMachineFactory;
    private final MeterRegistry meterRegistry;
    private final ExecutorService sagaExecutor;

    @Autowired
    public SagaOrchestrator(
            PaymentRepository paymentRepository,
            SagaStepRepository sagaStepRepository,
            AccountServicePort accountServicePort,
            LedgerServicePort ledgerServicePort,
            PaymentStateMachineFactory stateMachineFactory,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.sagaStepRepository = Objects.requireNonNull(sagaStepRepository, "sagaStepRepository must not be null");
        this.accountServicePort = Objects.requireNonNull(accountServicePort, "accountServicePort must not be null");
        this.ledgerServicePort = Objects.requireNonNull(ledgerServicePort, "ledgerServicePort must not be null");
        this.stateMachineFactory = Objects.requireNonNull(stateMachineFactory, "stateMachineFactory must not be null");
        this.meterRegistry = meterRegistry;
        this.sagaExecutor = Executors.newFixedThreadPool(
                Math.max(4, Runtime.getRuntime().availableProcessors() * 2),
                r -> {
                    Thread t = new Thread(r);
                    t.setName("saga-orchestrator-" + t.threadId());
                    t.setDaemon(true);
                    return t;
                }
        );
    }

    /**
     * Executes the 5 forward saga steps for a payment in strict sequence.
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
                sagaStepRepository.save(step);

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
     * Executes compensating actions for completed steps in reverse order (Credit -> Debit -> Hold).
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
                .filter(s -> s.getStepName() == StepName.CREDIT || s.getStepName() == StepName.DEBIT || s.getStepName() == StepName.HOLD)
                .sorted(Comparator.comparingInt(SagaStep::getStepOrder).reversed())
                .toList();

        for (SagaStep step : compensableSteps) {
            long startTime = System.currentTimeMillis();
            step.startCompensation();
            sagaStepRepository.save(step);

            try {
                executeCompensationActionWithTimeout(payment, step);
                step.completeCompensation();
                sagaStepRepository.save(step);

                long duration = System.currentTimeMillis() - startTime;
                recordMetric(step.getStepName().name(), "compensated", duration);
                log.info("Compensated step {} for payment {}", step.getStepName(), payment.getId());
            } catch (Exception ex) {
                long duration = System.currentTimeMillis() - startTime;
                String errorMsg = "Compensation error for step " + step.getStepName() + ": " +
                        (ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage());
                log.error("Failed to compensate step {} for payment {}: {}", step.getStepName(), payment.getId(), errorMsg, ex);
                recordMetric(step.getStepName().name(), "compensation_error", duration);
                step.fail(errorMsg);
                sagaStepRepository.save(step);
            }
        }

        payment.sendEvent(PaymentEvent.COMPENSATED);
        payment.setCompletedAt(Instant.now());
        Payment savedPayment = paymentRepository.save(payment);
        if (savedPayment != null) payment.setVersion(savedPayment.getVersion());

        log.warn("Payment {} compensation workflow finished with status {}", savedPayment.getId(), savedPayment.getStatus());
        return savedPayment;
    }

    // --- Private Step Execution Methods ---

    private void executeStep(Payment payment, SagaStep step) throws Exception {
        step.start();
        sagaStepRepository.save(step);

        switch (step.getStepName()) {
            case VALIDATE -> {
                payment.sendEvent(PaymentEvent.VALIDATE);
                runWithTimeout(() -> validatePayment(payment));
                payment.sendEvent(PaymentEvent.PASS_VALIDATION);
                step.complete();
                sagaStepRepository.save(step);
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
                sagaStepRepository.save(step);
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
                sagaStepRepository.save(step);
                Payment saved = paymentRepository.save(payment);
                if (saved != null) payment.setVersion(saved.getVersion());
            }
            case CREDIT -> {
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
                sagaStepRepository.save(step);
                Payment saved = paymentRepository.save(payment);
                if (saved != null) payment.setVersion(saved.getVersion());
            }
            case CONFIRM -> {
                payment.sendEvent(PaymentEvent.CONFIRM);
                step.complete();
                sagaStepRepository.save(step);
                payment.setCompletedAt(Instant.now());
                Payment saved = paymentRepository.save(payment);
                if (saved != null) payment.setVersion(saved.getVersion());
            }
        }
    }

    private void executeCompensationActionWithTimeout(Payment payment, SagaStep step) throws Exception {
        runWithTimeout(() -> {
            switch (step.getStepName()) {
                case CREDIT -> ledgerServicePort.reverseTransaction(payment.getId(), payment.getIdempotencyKey());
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

        List<SagaStep> newSteps = List.of(
                new SagaStep(payment.getId(), StepName.VALIDATE, 1),
                new SagaStep(payment.getId(), StepName.HOLD, 2),
                new SagaStep(payment.getId(), StepName.DEBIT, 3),
                new SagaStep(payment.getId(), StepName.CREDIT, 4),
                new SagaStep(payment.getId(), StepName.CONFIRM, 5)
        );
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

    @Override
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

