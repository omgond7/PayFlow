package com.payflow.payment.usecase;

import com.payflow.account.adapter.out.persistence.JpaAccountRepository;
import com.payflow.account.adapter.out.persistence.JpaHoldRepository;
import com.payflow.account.adapter.out.persistence.JpaPaymentCreditRepository;
import com.payflow.account.domain.Account;
import com.payflow.account.domain.AccountType;
import com.payflow.account.port.HoldRepository;
import com.payflow.account.usecase.AccountService;
import com.payflow.account.usecase.AccountWithBalance;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 43: End-to-End Integration Test for Full Payment Flow.
 * Validates the complete multi-service lifecycle:
 * 1. Account Creation
 * 2. Payment Initiation (Outbox-driven CREATED)
 * 3. Saga Orchestration (Forward 5-step execution to COMPLETED)
 * 4. Sender & Receiver Balance verification
 * 5. Immutable Double-Entry Ledger verification (Sum = 0 invariant)
 * 6. Idempotent Replay verification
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
        "spring.datasource.url=jdbc:h2:mem:e2e_payment_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_NAME=NULL",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.generate-ddl=true"
})
public class PaymentFullFlowE2ETest {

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
    private PaymentStateMachineFactory stateMachineFactory;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OutboxWriter outboxWriter;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    private SagaOrchestrator sagaOrchestrator;

    @BeforeEach
    void setUp() {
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
                accountService.debitAccount(accountId, paymentId, amount, currency);
            }

            @Override
            public void reverseDebit(UUID accountId, UUID paymentId) {
                accountService.reverseDebit(accountId, paymentId);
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
                ledgerService.postTransaction(paymentId, sourceAccountId, destAccountId, amount, currency, idempotencyKey, "Saga transfer");
            }

            @Override
            public void reverseTransaction(UUID paymentId, String idempotencyKey) {
                ledgerService.reverseTransaction(paymentId, idempotencyKey, "Saga reversal");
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
    @DisplayName("Full End-to-End Payment Flow: CREATED -> COMPLETED with balance, ledger zero-sum, and idempotency verification")
    void testEndToEndFullPaymentFlow() {
        // Seed Accounts: Alice (10,000 INR) and Bob (2,000 INR)
        Account alice = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 10000L);
        Account bob = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 2000L);
        UUID aliceAccountId = alice.getId();
        UUID bobAccountId = bob.getId();

        String idempotencyKey = "e2e-idem-key-" + UUID.randomUUID();
        long transferAmount = 3000L;

        // --- STEP 1: Create Payment via PaymentService (Outbox-Driven) ---
        Payment payment = paymentService.createPayment(
                idempotencyKey,
                aliceAccountId,
                bobAccountId,
                transferAmount,
                "INR",
                "E2E Transfer Alice to Bob",
                "{\"channel\":\"web\"}"
        );

        assertNotNull(payment.getId());
        assertEquals(PaymentStatus.CREATED, payment.getStatus());
        assertEquals(transferAmount, payment.getAmount());

        // Verify outbox event 'saga.start' in outbox_events table
        Integer outboxCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND event_type = 'saga.start'",
                Integer.class,
                payment.getId().toString()
        );
        assertEquals(1, outboxCount);

        // --- STEP 2: Execute Saga Orchestrator ---
        Payment completedPayment = sagaOrchestrator.executePayment(payment);

        // 1. Verify Payment Lifecycle reached COMPLETED
        assertNotNull(completedPayment);
        assertEquals(PaymentStatus.COMPLETED, completedPayment.getStatus());
        assertNotNull(completedPayment.getCompletedAt());

        // 2. Verify all 6 Saga Steps (validate, hold, debit, credit, ledger, confirm) are COMPLETED
        List<SagaStep> sagaSteps = sagaStepRepository.findByPaymentId(payment.getId());
        assertEquals(6, sagaSteps.size());
        for (SagaStep step : sagaSteps) {
            assertEquals(StepStatus.COMPLETED, step.getStatus(), "Step " + step.getStepName() + " must be COMPLETED");
            assertNotNull(step.getCompletedAt());
        }

        // 2b. The terminal state and its payment.completed event were committed together
        Integer completedEvents = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND event_type = 'payment.completed'",
                Integer.class,
                payment.getId().toString()
        );
        assertEquals(1, completedEvents, "Exactly one payment.completed outbox event must be written");
        String completedPayload = jdbcTemplate.queryForObject(
                "SELECT payload FROM outbox_events WHERE aggregate_id = ? AND event_type = 'payment.completed'",
                String.class,
                payment.getId().toString()
        );
        assertTrue(completedPayload.contains("COMPLETED"), "Event payload must carry the terminal status");
        Integer compensatedEvents = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND event_type = 'payment.compensated'",
                Integer.class,
                payment.getId().toString()
        );
        assertEquals(0, compensatedEvents);

        // 3. Verify Balances in Account Service
        AccountWithBalance updatedAlice = accountService.getAccount(aliceAccountId);
        AccountWithBalance updatedBob = accountService.getAccount(bobAccountId);

        // Alice: 10,000 - 3,000 = 7,000 INR
        assertEquals(7000L, updatedAlice.account().getBalance(), "Sender balance must be debited by 3000");
        assertEquals(7000L, updatedAlice.availableBalance());

        // Bob: 2,000 + 3,000 = 5,000 INR
        assertEquals(5000L, updatedBob.account().getBalance(), "Receiver balance must be credited by 3000");
        assertEquals(5000L, updatedBob.availableBalance());

        // Verify no active holds remain on Alice's account
        long activeHolds = holdRepository.sumActiveHolds(aliceAccountId);
        assertEquals(0L, activeHolds, "All fund holds must be captured or cleared");

        // 4. Verify Immutable Double-Entry Ledger (Sum = 0 Invariant)
        List<LedgerEntry> aliceEntries = ledgerRepository.findEntriesByAccountId(aliceAccountId, 10);
        List<LedgerEntry> bobEntries = ledgerRepository.findEntriesByAccountId(bobAccountId, 10);

        assertEquals(1, aliceEntries.size());
        assertEquals(-3000L, aliceEntries.get(0).getAmount());
        assertEquals(-3000L, aliceEntries.get(0).getBalanceAfter());

        assertEquals(1, bobEntries.size());
        assertEquals(3000L, bobEntries.get(0).getAmount());
        assertEquals(3000L, bobEntries.get(0).getBalanceAfter());

        long ledgerSum = aliceEntries.get(0).getAmount() + bobEntries.get(0).getAmount();
        assertEquals(0L, ledgerSum, "Double-entry ledger balance invariant violated: entries must sum to exactly 0");

        // 5. Verify Idempotent Replay
        Payment replayedPayment = paymentService.createPayment(
                idempotencyKey,
                aliceAccountId,
                bobAccountId,
                transferAmount,
                "INR",
                "Duplicate call",
                null
        );

        assertEquals(payment.getId(), replayedPayment.getId());

        // Ensure balances did not change on replay
        assertEquals(7000L, accountService.getAccount(aliceAccountId).account().getBalance());
        assertEquals(5000L, accountService.getAccount(bobAccountId).account().getBalance());

        // Ensure no duplicate ledger entries were written
        assertEquals(1, ledgerRepository.findEntriesByAccountId(aliceAccountId, 10).size());
        assertEquals(1, ledgerRepository.findEntriesByAccountId(bobAccountId, 10).size());
    }

    @Test
    @DisplayName("Historical Balance Audit: getBalanceAtTime reflects exact balance state after payment completion")
    void testHistoricalBalanceAuditAfterPayment() {
        UUID systemReserveId = UUID.randomUUID();
        Account alice = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 10000L);
        Account bob = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 2000L);
        UUID aliceAccountId = alice.getId();
        UUID bobAccountId = bob.getId();

        // Establish initial ledger baseline: 10,000 for Alice and 2,000 for Bob from System Reserve
        ledgerService.postTransaction(UUID.randomUUID(), systemReserveId, aliceAccountId, 10000L, "INR", "init-alice-" + UUID.randomUUID(), "Initial");
        ledgerService.postTransaction(UUID.randomUUID(), systemReserveId, bobAccountId, 2000L, "INR", "init-bob-" + UUID.randomUUID(), "Initial");

        String idempotencyKey = "e2e-hist-" + UUID.randomUUID();
        long transferAmount = 4000L;

        Payment payment = paymentService.createPayment(
                idempotencyKey,
                aliceAccountId,
                bobAccountId,
                transferAmount,
                "INR",
                "Historical audit test",
                null
        );

        sagaOrchestrator.executePayment(payment);

        // Query historical ledger balance
        Optional<Long> aliceBalance = ledgerRepository.getBalanceAtTime(aliceAccountId, Instant.now());
        Optional<Long> bobBalance = ledgerRepository.getBalanceAtTime(bobAccountId, Instant.now());

        assertTrue(aliceBalance.isPresent());
        assertEquals(6000L, aliceBalance.get(), "Alice ledger balance after 4000 debit from 10000 must be 6000");

        assertTrue(bobBalance.isPresent());
        assertEquals(6000L, bobBalance.get(), "Bob ledger balance after 4000 credit from 2000 must be 6000");
    }

    @Test
    @DisplayName("Integrated Payment Service Flow: createAndExecutePayment completes saga synchronously")
    void testPaymentServiceCreateAndExecutePayment() {
        PaymentService wiredService = new PaymentService(paymentRepository, outboxWriter, sagaOrchestrator);

        Account alice = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 8000L);
        Account bob = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 1000L);

        String idempotencyKey = "e2e-sync-flow-" + UUID.randomUUID();
        long amount = 2500L;

        Payment result = new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                .execute(status -> wiredService.createAndExecutePayment(
                        idempotencyKey,
                        alice.getId(),
                        bob.getId(),
                        amount,
                        "INR",
                        "Sync flow test",
                        null
                ));

        assertNotNull(result);
        assertEquals(PaymentStatus.COMPLETED, result.getStatus());

        AccountWithBalance aliceBal = accountService.getAccount(alice.getId());
        AccountWithBalance bobBal = accountService.getAccount(bob.getId());
        assertEquals(5500L, aliceBal.account().getBalance());
        assertEquals(3500L, bobBal.account().getBalance());
    }

    @Test
    @DisplayName("Integrated Payment Service Flow: createPayment triggers async saga execution to COMPLETED")
    void testPaymentServiceAsyncPaymentFlow() {
        PaymentService wiredService = new PaymentService(paymentRepository, outboxWriter, sagaOrchestrator);

        Account alice = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 5000L);
        Account bob = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 500L);

        String idempotencyKey = "e2e-async-flow-" + UUID.randomUUID();
        long amount = 1500L;

        Payment initial = new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                .execute(status -> wiredService.createPayment(
                        idempotencyKey,
                        alice.getId(),
                        bob.getId(),
                        amount,
                        "INR",
                        "Async flow test",
                        null
                ));

        assertNotNull(initial);
        assertEquals(PaymentStatus.CREATED, initial.getStatus());

        // Wait for async saga execution to complete
        org.awaitility.Awaitility.await()
                .atMost(java.time.Duration.ofSeconds(5))
                .untilAsserted(() -> {
                    Payment updated = paymentRepository.findById(initial.getId()).orElseThrow();
                    assertEquals(PaymentStatus.COMPLETED, updated.getStatus());
                });

        AccountWithBalance aliceBal = accountService.getAccount(alice.getId());
        AccountWithBalance bobBal = accountService.getAccount(bob.getId());
        assertEquals(3500L, aliceBal.account().getBalance());
        assertEquals(2000L, bobBal.account().getBalance());
    }
}
