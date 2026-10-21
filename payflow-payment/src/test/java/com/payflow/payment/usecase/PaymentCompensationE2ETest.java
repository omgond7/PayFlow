package com.payflow.payment.usecase;

import com.payflow.account.adapter.out.persistence.JpaAccountRepository;
import com.payflow.account.adapter.out.persistence.JpaHoldRepository;
import com.payflow.account.adapter.out.persistence.JpaPaymentCreditRepository;
import com.payflow.account.domain.Account;
import com.payflow.account.domain.AccountType;
import com.payflow.account.port.HoldRepository;
import com.payflow.account.usecase.AccountService;
import com.payflow.account.usecase.AccountWithBalance;
import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.OutboxWriter;
import com.payflow.ledger.adapter.out.persistence.JpaLedgerRepository;
import com.payflow.ledger.domain.LedgerEntry;
import com.payflow.ledger.port.LedgerRepository;
import com.payflow.ledger.usecase.LedgerService;
import com.payflow.payment.adapter.out.persistence.JpaPaymentRepository;
import com.payflow.payment.adapter.out.persistence.JpaSagaStepRepository;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStateMachineConfig;
import com.payflow.payment.domain.PaymentStateMachineFactory;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.domain.SagaStep;
import com.payflow.payment.domain.StepName;
import com.payflow.payment.domain.StepStatus;
import com.payflow.payment.port.AccountServicePort;
import com.payflow.payment.port.LedgerServicePort;
import com.payflow.payment.port.PaymentRepository;
import com.payflow.payment.port.SagaStepRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 44: End-to-End Integration Test for Saga Compensation Flows.
 * Validates failure handling and reverse compensation across all failure modes:
 * 1. Insufficient Funds at HOLD step (Step 2 failure) -> COMPENSATED, balances unchanged.
 * 2. Downstream Ledger Failure at CREDIT step (Step 4 failure) -> Reverse Debit & Release Hold, balances restored.
 * 3. Account Debit Failure at DEBIT step (Step 3 failure) -> Release Hold, balances restored.
 * 4. Validation Failure at VALIDATE step (Step 1 failure) -> Fast fail, zero side effects.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@EntityScan(basePackages = {
        "com.payflow.payment.domain",
        "com.payflow.account.domain",
        "com.payflow.ledger.domain",
        "com.payflow.common.outbox"
})
@EnableJpaRepositories(basePackages = {
        "com.payflow.payment.adapter.out.persistence",
        "com.payflow.account.adapter.out.persistence",
        "com.payflow.ledger.adapter.out.persistence"
})
@Import({
        JpaPaymentRepository.class,
        JpaSagaStepRepository.class,
        JpaAccountRepository.class,
        JpaHoldRepository.class,
        JpaPaymentCreditRepository.class,
        JpaLedgerRepository.class,
        OutboxWriter.class,
        AccountService.class,
        LedgerService.class,
        PaymentService.class,
        PaymentStateMachineConfig.class,
        PaymentStateMachineFactory.class
})
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:compensation_test_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_NAME=NULL",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.generate-ddl=true"
})
public class PaymentCompensationE2ETest {

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private SagaStepRepository sagaStepRepository;

    @Autowired
    private HoldRepository holdRepository;

    @Autowired
    private LedgerRepository ledgerRepository;

    @Autowired
    private AccountService accountService;

    @Autowired
    private LedgerService ledgerService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private OutboxWriter outboxWriter;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired
    private PaymentStateMachineFactory stateMachineFactory;

    private SagaOrchestrator sagaOrchestrator;
    private AtomicBoolean simulateLedgerCreditFailure;
    private AtomicBoolean simulateAccountDebitFailure;
    private AtomicBoolean loseNextReverseDebitResponse;
    private java.util.concurrent.atomic.AtomicInteger reverseDebitCalls;

    @BeforeEach
    void setUp() {
        simulateLedgerCreditFailure = new AtomicBoolean(false);
        simulateAccountDebitFailure = new AtomicBoolean(false);
        loseNextReverseDebitResponse = new AtomicBoolean(false);
        reverseDebitCalls = new java.util.concurrent.atomic.AtomicInteger();

        AccountServicePort accountServicePort = new AccountServicePort() {
            @Override
            public void creditAccount(UUID accountId, UUID paymentId, long amount, String currency) {
                accountService.creditAccount(accountId, paymentId, amount, currency);
            }

            @Override
            public void reverseCredit(UUID accountId, UUID paymentId) {
                accountService.reverseCredit(accountId, paymentId);
            }

            @Override
            public void holdFunds(UUID accountId, UUID paymentId, long amount, String currency) {
                accountService.holdFunds(accountId, paymentId, amount, currency);
            }

            @Override
            public void debitAccount(UUID accountId, UUID paymentId, long amount, String currency) {
                if (simulateAccountDebitFailure.get()) {
                    throw new RuntimeException("Simulated account debit connection failure");
                }
                accountService.debitAccount(accountId, paymentId, amount, currency);
            }

            @Override
            public void reverseDebit(UUID accountId, UUID paymentId) {
                reverseDebitCalls.incrementAndGet();
                accountService.reverseDebit(accountId, paymentId);
                // The reversal committed but the caller never saw the response (timeout, dropped connection)
                if (loseNextReverseDebitResponse.compareAndSet(true, false)) {
                    throw new RuntimeException("Simulated lost response after ReverseDebit committed");
                }
            }

            @Override
            public void releaseFunds(UUID accountId, UUID paymentId) {
                accountService.releaseFunds(accountId, paymentId);
            }
        };

        LedgerServicePort ledgerServicePort = new LedgerServicePort() {
            @Override
            public void postTransaction(UUID paymentId, UUID sourceAccountId, UUID destAccountId,
                                        long amount, String currency, String idempotencyKey) {
                if (simulateLedgerCreditFailure.get()) {
                    throw new RuntimeException("Simulated ledger service 503 Service Unavailable");
                }
                ledgerService.postTransaction(paymentId, sourceAccountId, destAccountId, amount, currency, idempotencyKey, "Transfer");
            }

            @Override
            public void reverseTransaction(UUID paymentId, String idempotencyKey) {
                ledgerService.reverseTransaction(paymentId, idempotencyKey, "Compensating reversal");
            }
        };

        sagaOrchestrator = new SagaOrchestrator(
                paymentRepository,
                sagaStepRepository,
                accountServicePort,
                ledgerServicePort,
                stateMachineFactory,
                new SimpleMeterRegistry(),
                outboxWriter,
                transactionManager
        );
    }

    @AfterEach
    void tearDown() {
        if (sagaOrchestrator != null) {
            sagaOrchestrator.destroy();
        }
    }

    @Test
    @DisplayName("1. Insufficient Funds at HOLD Step: payment reaches COMPENSATED, balances unchanged, 0 active holds")
    void testCompensation_InsufficientFundsAtHoldStep() {
        // Alice starts with 1,000 INR; Bob starts with 2,000 INR
        Account alice = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 1000L);
        Account bob = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 2000L);
        UUID aliceId = alice.getId();
        UUID bobId = bob.getId();

        // Attempt payment of 5,000 INR (exceeding Alice's 1,000 INR balance)
        String idempotencyKey = "comp-insufficient-" + UUID.randomUUID();
        Payment payment = paymentService.createPayment(
                idempotencyKey,
                aliceId,
                bobId,
                5000L,
                "INR",
                "Excessive Payment",
                null
        );

        Payment finalPayment = sagaOrchestrator.executePayment(payment);

        // 1. Verify Payment is COMPENSATED (or FAILED)
        assertNotNull(finalPayment);
        assertEquals(PaymentStatus.COMPENSATED, finalPayment.getStatus());
        assertNotNull(finalPayment.getErrorMessage());
        assertTrue(finalPayment.getErrorMessage().contains("Insufficient funds")
                || finalPayment.getErrorMessage().contains("balance"));

        // 2. Verify Step 2 (HOLD) is marked FAILED
        List<SagaStep> steps = sagaStepRepository.findByPaymentId(payment.getId());
        SagaStep holdStep = steps.stream().filter(s -> s.getStepName() == StepName.HOLD).findFirst().orElseThrow();
        assertEquals(StepStatus.FAILED, holdStep.getStatus());

        // 3. Verify Balances Remain Exactly Unchanged
        AccountWithBalance aliceAfter = accountService.getAccount(aliceId);
        AccountWithBalance bobAfter = accountService.getAccount(bobId);

        assertEquals(1000L, aliceAfter.account().getBalance(), "Alice's balance must remain 1000 INR");
        assertEquals(1000L, aliceAfter.availableBalance(), "Alice's available balance must remain 1000 INR");
        assertEquals(0L, aliceAfter.activeHolds(), "No active holds should remain on Alice's account");

        assertEquals(2000L, bobAfter.account().getBalance(), "Bob was credited then debited back, so his balance must be 2000 INR");
        assertEquals(2000L, bobAfter.availableBalance(), "Bob's available balance must remain 2000 INR");

        // 4. Verify Zero Ledger Entries Written
        List<LedgerEntry> aliceEntries = ledgerRepository.findEntriesByAccountId(aliceId, 10);
        List<LedgerEntry> bobEntries = ledgerRepository.findEntriesByAccountId(bobId, 10);
        assertTrue(aliceEntries.isEmpty(), "No ledger entries should exist for Alice");
        assertTrue(bobEntries.isEmpty(), "No ledger entries should exist for Bob");
    }

    @Test
    @DisplayName("2. Downstream Ledger Failure at CREDIT Step: reverses DEBIT and releases HOLD, restoring balances to original")
    void testCompensation_CreditFailureReversesDebitAndHold() {
        // Alice starts with 10,000 INR; Bob starts with 2,000 INR
        Account alice = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 10000L);
        Account bob = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 2000L);
        UUID aliceId = alice.getId();
        UUID bobId = bob.getId();

        // Enable ledger failure at Step 4 (CREDIT)
        simulateLedgerCreditFailure.set(true);

        String idempotencyKey = "comp-credit-fail-" + UUID.randomUUID();
        Payment payment = paymentService.createPayment(
                idempotencyKey,
                aliceId,
                bobId,
                3000L,
                "INR",
                "Credit Failure Test",
                null
        );

        Payment finalPayment = sagaOrchestrator.executePayment(payment);

        // 1. Verify Payment reaches COMPENSATED
        assertNotNull(finalPayment);
        assertEquals(PaymentStatus.COMPENSATED, finalPayment.getStatus());
        assertTrue(finalPayment.getErrorMessage().contains("Simulated ledger service 503"));

        // 2. Verify Step States: VALIDATE=COMPLETED, HOLD/DEBIT/CREDIT=COMPENSATED, LEDGER=FAILED
        List<SagaStep> steps = sagaStepRepository.findByPaymentId(payment.getId());
        SagaStep debitStep = steps.stream().filter(s -> s.getStepName() == StepName.DEBIT).findFirst().orElseThrow();
        SagaStep holdStep = steps.stream().filter(s -> s.getStepName() == StepName.HOLD).findFirst().orElseThrow();
        SagaStep creditStep = steps.stream().filter(s -> s.getStepName() == StepName.CREDIT).findFirst().orElseThrow();
        SagaStep ledgerStep = steps.stream().filter(s -> s.getStepName() == StepName.LEDGER).findFirst().orElseThrow();

        assertEquals(StepStatus.FAILED, ledgerStep.getStatus(), "LEDGER step must be FAILED");
        assertEquals(StepStatus.COMPENSATED, creditStep.getStatus(), "CREDIT step must be COMPENSATED (destination credit reversed)");
        assertEquals(StepStatus.COMPENSATED, debitStep.getStatus(), "DEBIT step must be COMPENSATED");
        assertEquals(StepStatus.COMPENSATED, holdStep.getStatus(), "HOLD step must be COMPENSATED");

        // 2b. The compensated terminal state was announced exactly once, and nothing claims completion
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND event_type = 'payment.compensated'",
                Integer.class, payment.getId().toString()));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND event_type = 'payment.completed'",
                Integer.class, payment.getId().toString()));

        // 3. Verify Balances are Restored (Alice: 10,000 INR, Bob: 2,000 INR)
        AccountWithBalance aliceAfter = accountService.getAccount(aliceId);
        AccountWithBalance bobAfter = accountService.getAccount(bobId);

        assertEquals(10000L, aliceAfter.account().getBalance(), "Alice's debited funds must be fully refunded via reverseDebit");
        assertEquals(10000L, aliceAfter.availableBalance(), "Alice's available balance must be 10000 INR");
        assertEquals(0L, aliceAfter.activeHolds(), "All active holds must be released");

        assertEquals(2000L, bobAfter.account().getBalance(), "Bob's balance must remain 2000 INR");
        assertEquals(2000L, bobAfter.availableBalance(), "Bob's available balance must remain 2000 INR");
    }

    @Test
    @DisplayName("2b. Compensation retry after a lost ReverseDebit response refunds the source exactly once")
    void testCompensation_RetryAfterLostReverseDebitResponseDoesNotRefundTwice() {
        Account alice = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 10000L);
        Account bob = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 2000L);

        // The ledger fails at the LEDGER step, forcing compensation. The first ReverseDebit commits its
        // refund but reports failure, so the saga retries it.
        simulateLedgerCreditFailure.set(true);
        loseNextReverseDebitResponse.set(true);

        Payment payment = paymentService.createPayment(
                "comp-lost-response-" + UUID.randomUUID(),
                alice.getId(),
                bob.getId(),
                3000L,
                "INR",
                "Lost response during compensation",
                null
        );

        Payment finalPayment = sagaOrchestrator.executePayment(payment);

        assertEquals(PaymentStatus.COMPENSATED, finalPayment.getStatus());
        assertFalse(finalPayment.getErrorMessage().contains("CRITICAL"), "The retry succeeded, so no manual follow-up is needed");
        assertEquals(2, reverseDebitCalls.get(), "The saga must have retried ReverseDebit after the lost response");

        AccountWithBalance aliceAfter = accountService.getAccount(alice.getId());
        assertEquals(10000L, aliceAfter.account().getBalance(),
                "Alice was debited 3000 and refunded once; a double refund would leave her with 13000");
        assertEquals(0L, aliceAfter.activeHolds());
        assertEquals(2000L, accountService.getAccount(bob.getId()).account().getBalance());

        List<SagaStep> steps = sagaStepRepository.findByPaymentId(payment.getId());
        assertEquals(StepStatus.COMPENSATED,
                steps.stream().filter(s -> s.getStepName() == StepName.DEBIT).findFirst().orElseThrow().getStatus());

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND event_type = 'DebitReversed'",
                Integer.class, alice.getId().toString()), "Exactly one DebitReversed event");
    }

    @Test
    @DisplayName("3. Account Debit Failure at DEBIT Step: releases HOLD, leaving balances intact")
    void testCompensation_DebitFailureReleasesHold() {
        Account alice = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 8000L);
        Account bob = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 1500L);
        UUID aliceId = alice.getId();
        UUID bobId = bob.getId();

        // Enable failure at Step 3 (DEBIT)
        simulateAccountDebitFailure.set(true);

        String idempotencyKey = "comp-debit-fail-" + UUID.randomUUID();
        Payment payment = paymentService.createPayment(
                idempotencyKey,
                aliceId,
                bobId,
                2500L,
                "INR",
                "Debit Failure Test",
                null
        );

        Payment finalPayment = sagaOrchestrator.executePayment(payment);

        // 1. Verify Payment reaches COMPENSATED
        assertNotNull(finalPayment);
        assertEquals(PaymentStatus.COMPENSATED, finalPayment.getStatus());
        assertTrue(finalPayment.getErrorMessage().contains("Simulated account debit connection failure"));

        // 2. Verify HOLD step is COMPENSATED and DEBIT step is FAILED
        List<SagaStep> steps = sagaStepRepository.findByPaymentId(payment.getId());
        SagaStep holdStep = steps.stream().filter(s -> s.getStepName() == StepName.HOLD).findFirst().orElseThrow();
        SagaStep debitStep = steps.stream().filter(s -> s.getStepName() == StepName.DEBIT).findFirst().orElseThrow();

        assertEquals(StepStatus.FAILED, debitStep.getStatus());
        assertEquals(StepStatus.COMPENSATED, holdStep.getStatus());

        // 3. Verify Balances Remain Untouched
        AccountWithBalance aliceAfter = accountService.getAccount(aliceId);
        AccountWithBalance bobAfter = accountService.getAccount(bobId);

        assertEquals(8000L, aliceAfter.account().getBalance(), "Alice's balance must remain 8000 INR");
        assertEquals(8000L, aliceAfter.availableBalance(), "Alice's available balance must remain 8000 INR");
        assertEquals(0L, aliceAfter.activeHolds(), "Alice's hold must be released");

        assertEquals(1500L, bobAfter.account().getBalance(), "Bob's balance must remain 1500 INR");
    }

    @Test
    @DisplayName("4. Validation Failure: fast fails before saga execution without modifying any accounts")
    void testValidationFailure_ZeroSideEffects() {
        Account alice = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 5000L);
        UUID aliceId = alice.getId();

        // Self-payment (source == dest)
        org.junit.jupiter.api.Assertions.assertThrows(PayFlowException.class, () ->
                paymentService.createPayment(
                        "comp-val-" + UUID.randomUUID(),
                        aliceId,
                        aliceId,
                        1000L,
                        "INR",
                        "Self transfer",
                        null
                ));

        // Alice balance remains 5000
        assertEquals(5000L, accountService.getAccount(aliceId).account().getBalance());
        assertEquals(0L, holdRepository.sumActiveHolds(aliceId));
    }
}
