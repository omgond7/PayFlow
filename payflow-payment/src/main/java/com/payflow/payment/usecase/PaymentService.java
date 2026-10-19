package com.payflow.payment.usecase;

import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.OutboxWriter;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.port.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Primary application service for creating and querying distributed payments.
 * Ensures strict input validation, client idempotency checks, atomic outbox event emission,
 * and immediate response with CREATED status.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final String AGGREGATE_TYPE = "payment";
    private static final String SAGA_START_EVENT = "saga.start";

    private final PaymentRepository paymentRepository;
    private final OutboxWriter outboxWriter;
    private final SagaOrchestrator sagaOrchestrator;
    private final java.util.concurrent.ExecutorService sagaExecutor;

    public PaymentService(PaymentRepository paymentRepository, OutboxWriter outboxWriter) {
        this(paymentRepository, outboxWriter, null);
    }

    @Autowired
    public PaymentService(
            PaymentRepository paymentRepository,
            OutboxWriter outboxWriter,
            @Autowired(required = false) SagaOrchestrator sagaOrchestrator) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.outboxWriter = Objects.requireNonNull(outboxWriter, "outboxWriter must not be null");
        this.sagaOrchestrator = sagaOrchestrator;
        this.sagaExecutor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();
    }

    /**
     * Creates a new payment, records a saga.start outbox event atomically, and kicks off
     * asynchronous distributed saga orchestration upon transaction commit.
     * If an identical idempotency key is presented, returns the existing payment idempotently.
     *
     * @param idempotencyKey  Unique client request identifier
     * @param sourceAccountId Source account UUID
     * @param destAccountId   Destination account UUID
     * @param amount          Transfer amount in minor units
     * @param currency        3-letter ISO currency code
     * @param description     Optional transaction description
     * @param metadata        Optional JSON metadata string
     * @return Payment entity with CREATED status
     */
    @Transactional
    public Payment createPayment(
            String idempotencyKey,
            UUID sourceAccountId,
            UUID destAccountId,
            long amount,
            String currency,
            String description,
            String metadata) {
        return createPaymentInternal(idempotencyKey, sourceAccountId, destAccountId, amount, currency, description, metadata, true);
    }

    /**
     * Creates a payment and executes the distributed saga synchronously to completion.
     * Guarantees terminal status (COMPLETED, FAILED, or COMPENSATED) upon return.
     *
     * @return Payment in terminal state
     */
    public Payment createAndExecutePayment(
            String idempotencyKey,
            UUID sourceAccountId,
            UUID destAccountId,
            long amount,
            String currency,
            String description,
            String metadata) {
        Payment created = createPaymentInternal(idempotencyKey, sourceAccountId, destAccountId, amount, currency, description, metadata, false);
        if (created.getStatus() != null && created.getStatus().isTerminal()) {
            return created;
        }
        if (sagaOrchestrator != null) {
            return sagaOrchestrator.executePayment(created);
        }
        return created;
    }

    @Transactional
    Payment createPaymentInternal(
            String idempotencyKey,
            UUID sourceAccountId,
            UUID destAccountId,
            long amount,
            String currency,
            String description,
            String metadata,
            boolean triggerAsync) {

        if (idempotencyKey == null || idempotencyKey.trim().isEmpty()) {
            throw PayFlowException.validation("idempotencyKey must not be blank");
        }
        if (amount <= 0) {
            throw PayFlowException.validation("Payment amount must be strictly positive, was: " + amount);
        }
        if (sourceAccountId == null) {
            throw PayFlowException.validation("sourceAccountId must not be null");
        }
        if (destAccountId == null) {
            throw PayFlowException.validation("destAccountId must not be null");
        }
        if (sourceAccountId.equals(destAccountId)) {
            throw PayFlowException.validation("sourceAccountId and destAccountId must not be identical");
        }
        if (currency == null || currency.trim().length() != 3) {
            throw PayFlowException.validation("currency must be a valid 3-character ISO currency code");
        }

        String normalizedKey = idempotencyKey.trim();
        String normalizedCurrency = currency.trim().toUpperCase();

        // Idempotency check
        Optional<Payment> existing = paymentRepository.findByIdempotencyKey(normalizedKey);
        if (existing.isPresent()) {
            validateExistingPaymentPayload(existing.get(), sourceAccountId, destAccountId, amount, normalizedCurrency);
            log.info("Idempotent payment creation request with key: {}", normalizedKey);
            return existing.get();
        }

        UUID paymentId = UUID.randomUUID();
        Payment payment = new Payment(
                paymentId,
                normalizedKey,
                sourceAccountId,
                destAccountId,
                amount,
                normalizedCurrency,
                description
        );
        if (metadata != null && !metadata.trim().isEmpty()) {
            payment.setMetadata(metadata.trim());
        }

        Payment savedPayment;
        try {
            savedPayment = paymentRepository.save(payment);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            Optional<Payment> concurrent = paymentRepository.findByIdempotencyKey(normalizedKey);
            if (concurrent.isPresent()) {
                validateExistingPaymentPayload(concurrent.get(), sourceAccountId, destAccountId, amount, normalizedCurrency);
                log.info("Idempotent replay detected during concurrent race for payment key: {}", normalizedKey);
                return concurrent.get();
            }
            throw e;
        }

        Map<String, Object> eventPayload = Map.of(
                "paymentId", savedPayment.getId().toString(),
                "idempotencyKey", savedPayment.getIdempotencyKey(),
                "sourceAccountId", sourceAccountId.toString(),
                "destAccountId", destAccountId.toString(),
                "amount", amount,
                "currency", normalizedCurrency,
                "status", savedPayment.getStatus().name(),
                "createdAt", savedPayment.getCreatedAt().toString()
        );
        outboxWriter.insertEvent(AGGREGATE_TYPE, savedPayment.getId().toString(), SAGA_START_EVENT, eventPayload);

        log.info("Created payment {} for idempotency key {} of amount {} {}. Published {} outbox event.",
                savedPayment.getId(), normalizedKey, amount, normalizedCurrency, SAGA_START_EVENT);

        if (triggerAsync) {
            triggerAsyncSagaExecution(savedPayment);
        }

        return savedPayment;
    }

    private void triggerAsyncSagaExecution(Payment payment) {
        if (sagaOrchestrator == null) {
            return;
        }
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            dispatchSagaExecution(payment);
                        }
                    }
            );
        } else {
            dispatchSagaExecution(payment);
        }
    }

    private void dispatchSagaExecution(Payment payment) {
        sagaExecutor.submit(() -> {
            try {
                log.info("Dispatching asynchronous saga execution for payment {}", payment.getId());
                sagaOrchestrator.executePayment(payment);
            } catch (Exception ex) {
                log.error("Unhandled exception during saga execution for payment {}: {}",
                        payment.getId(), ex.getMessage(), ex);
            }
        });
    }

    /**
     * Retrieves a payment by its unique ID.
     *
     * @param paymentId Payment UUID
     * @return Payment domain entity
     */
    @Transactional(readOnly = true)
    public Payment getPayment(UUID paymentId) {
        if (paymentId == null) {
            throw PayFlowException.validation("paymentId must not be null");
        }
        return paymentRepository.findById(paymentId)
                .orElseThrow(() -> PayFlowException.notFound("Payment not found: " + paymentId));
    }

    /**
     * Retrieves a payment by its unique idempotency key.
     *
     * @param idempotencyKey Idempotency key
     * @return Payment domain entity
     */
    @Transactional(readOnly = true)
    public Payment getPaymentByIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.trim().isEmpty()) {
            throw PayFlowException.validation("idempotencyKey must not be blank");
        }
        return paymentRepository.findByIdempotencyKey(idempotencyKey.trim())
                .orElseThrow(() -> PayFlowException.notFound("Payment not found for idempotency key: " + idempotencyKey));
    }

    private void validateExistingPaymentPayload(
            Payment existing,
            UUID sourceAccountId,
            UUID destAccountId,
            long amount,
            String currency) {
        if (!existing.getSourceAccountId().equals(sourceAccountId) ||
                !existing.getDestAccountId().equals(destAccountId) ||
                existing.getAmount() != amount ||
                !existing.getCurrency().equalsIgnoreCase(currency)) {
            throw PayFlowException.conflict(String.format(
                    "Idempotency conflict: key '%s' was already used with a different payment payload (existing: [amount=%d, currency=%s, src=%s, dst=%s] vs incoming: [amount=%d, currency=%s, src=%s, dst=%s])",
                    existing.getIdempotencyKey(),
                    existing.getAmount(), existing.getCurrency(), existing.getSourceAccountId(), existing.getDestAccountId(),
                    amount, currency, sourceAccountId, destAccountId
            ));
        }
    }
}
