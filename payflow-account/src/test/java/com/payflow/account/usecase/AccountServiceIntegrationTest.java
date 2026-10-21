package com.payflow.account.usecase;

import com.payflow.account.adapter.out.persistence.JpaAccountRepository;
import com.payflow.account.adapter.out.persistence.JpaHoldRepository;
import com.payflow.account.adapter.out.persistence.JpaPaymentCreditRepository;
import com.payflow.account.domain.Account;
import com.payflow.account.domain.AccountType;
import com.payflow.account.domain.Hold;
import com.payflow.account.domain.HoldStatus;
import com.payflow.account.port.AccountRepository;
import com.payflow.account.port.HoldRepository;
import com.payflow.account.port.PaymentCreditRepository;
import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.OutboxEvent;
import com.payflow.common.outbox.OutboxWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@EntityScan(basePackages = {"com.payflow.account.domain", "com.payflow.common.outbox"})
@Import({JpaAccountRepository.class, JpaHoldRepository.class, JpaPaymentCreditRepository.class, OutboxWriter.class})
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:account_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_NAME=NULL",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.generate-ddl=true"
})
public class AccountServiceIntegrationTest {

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private HoldRepository holdRepository;

    @Autowired
    private PaymentCreditRepository paymentCreditRepository;

    @Autowired
    private OutboxWriter outboxWriter;

    @Autowired
    private TestEntityManager entityManager;

    private AccountService accountService;

    @BeforeEach
    void setUp() {
        accountService = new AccountService(accountRepository, holdRepository, outboxWriter, paymentCreditRepository);
    }

    @Test
    @DisplayName("End-to-End Account Lifecycle: Create -> Hold -> Debit -> Outbox verification")
    void testAccountLifecycle_CreateHoldDebit() {
        UUID ownerId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();

        // 1. Create account with 10,000 INR
        Account account = accountService.createAccount(ownerId, AccountType.USER, "INR", 10000L);
        assertNotNull(account.getId());
        assertEquals(10000L, account.getBalance());

        entityManager.flush();
        entityManager.clear();

        // 2. Check balance and active holds
        AccountWithBalance initialView = accountService.getAccount(account.getId());
        assertEquals(10000L, initialView.account().getBalance());
        assertEquals(0L, initialView.activeHolds());
        assertEquals(10000L, initialView.availableBalance());

        // 3. Place hold for 3,000 INR
        Hold hold = accountService.holdFunds(account.getId(), paymentId, 3000L, "INR", Duration.ofMinutes(15));
        assertNotNull(hold.getId());
        assertEquals(HoldStatus.ACTIVE, hold.getStatus());

        entityManager.flush();
        entityManager.clear();

        // 4. View balance with active hold
        AccountWithBalance heldView = accountService.getAccount(account.getId());
        assertEquals(10000L, heldView.account().getBalance());
        assertEquals(3000L, heldView.activeHolds());
        assertEquals(7000L, heldView.availableBalance());

        // 5. Debit account (capture hold)
        Account debited = accountService.debitAccount(account.getId(), paymentId, 3000L, "INR");
        assertEquals(7000L, debited.getBalance());

        entityManager.flush();
        entityManager.clear();

        // 6. View balance after debit
        AccountWithBalance postDebitView = accountService.getAccount(account.getId());
        assertEquals(7000L, postDebitView.account().getBalance());
        assertEquals(0L, postDebitView.activeHolds());
        assertEquals(7000L, postDebitView.availableBalance());

        // 7. Verify outbox events persisted in the same transaction
        List<OutboxEvent> outboxEvents = entityManager.getEntityManager()
                .createQuery("SELECT o FROM OutboxEvent o WHERE o.aggregateId = :id ORDER BY o.id ASC", OutboxEvent.class)
                .setParameter("id", account.getId().toString())
                .getResultList();

        assertEquals(3, outboxEvents.size());
        assertEquals("AccountCreated", outboxEvents.get(0).getEventType());
        assertEquals("FundsHeld", outboxEvents.get(1).getEventType());
        assertEquals("AccountDebited", outboxEvents.get(2).getEventType());
    }

    @Test
    @DisplayName("Hold & Release Flow: Create -> Hold -> Release -> Outbox verification")
    void testHoldAndReleaseFlow() {
        UUID ownerId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();

        Account account = accountService.createAccount(ownerId, AccountType.USER, "INR", 5000L);
        entityManager.flush();

        accountService.holdFunds(account.getId(), paymentId, 2000L, "INR");
        entityManager.flush();

        AccountWithBalance held = accountService.getAccount(account.getId());
        assertEquals(3000L, held.availableBalance());

        boolean released = accountService.releaseFunds(account.getId(), paymentId);
        assertTrue(released);

        entityManager.flush();
        entityManager.clear();

        AccountWithBalance postRelease = accountService.getAccount(account.getId());
        assertEquals(5000L, postRelease.availableBalance());
        assertEquals(0L, postRelease.activeHolds());

        // Verify outbox
        List<OutboxEvent> events = entityManager.getEntityManager()
                .createQuery("SELECT o FROM OutboxEvent o WHERE o.aggregateId = :id ORDER BY o.id ASC", OutboxEvent.class)
                .setParameter("id", account.getId().toString())
                .getResultList();

        assertEquals(3, events.size());
        assertEquals("AccountCreated", events.get(0).getEventType());
        assertEquals("FundsHeld", events.get(1).getEventType());
        assertEquals("FundsReleased", events.get(2).getEventType());
    }

    @Test
    @DisplayName("Hold -> Debit -> ReverseDebit refunds exactly once, however often the reversal is retried")
    void testDebitAndReverseFlow() {
        UUID paymentId = UUID.randomUUID();

        Account account = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 8000L);
        accountService.holdFunds(account.getId(), paymentId, 2500L, "INR");
        accountService.debitAccount(account.getId(), paymentId, 2500L, "INR");
        entityManager.flush();
        entityManager.clear();

        assertEquals(5500L, accountService.getAccount(account.getId()).account().getBalance());

        // The saga retries compensation (gRPC @Retry, 3 attempts, recovery), so repeat the reversal
        for (int attempt = 1; attempt <= 3; attempt++) {
            accountService.reverseDebit(account.getId(), paymentId);
            entityManager.flush();
            entityManager.clear();
        }

        AccountWithBalance reversed = accountService.getAccount(account.getId());
        assertEquals(8000L, reversed.account().getBalance(), "Three reversals must refund the source exactly once");
        assertEquals(0L, reversed.activeHolds());
        assertEquals(HoldStatus.RELEASED,
                holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.RELEASED).orElseThrow().getStatus());

        // A late retry of the original debit must not take the refunded money again
        PayFlowException ex = assertThrows(PayFlowException.class,
                () -> accountService.debitAccount(account.getId(), paymentId, 2500L, "INR"));
        assertEquals(ErrorCode.CONFLICT, ex.getCode());
        entityManager.clear();
        assertEquals(8000L, accountService.getAccount(account.getId()).account().getBalance());

        List<OutboxEvent> events = entityManager.getEntityManager()
                .createQuery("SELECT o FROM OutboxEvent o WHERE o.aggregateId = :id ORDER BY o.id ASC", OutboxEvent.class)
                .setParameter("id", account.getId().toString())
                .getResultList();

        assertEquals(4, events.size(), "Only one DebitReversed event, however many retries");
        assertEquals("AccountCreated", events.get(0).getEventType());
        assertEquals("FundsHeld", events.get(1).getEventType());
        assertEquals("AccountDebited", events.get(2).getEventType());
        assertEquals("DebitReversed", events.get(3).getEventType());
    }

    @Test
    @DisplayName("ReverseDebit on a payment whose debit never happened leaves the balance alone")
    void testReverseDebitBeforeDebitDoesNotCreateMoney() {
        UUID paymentId = UUID.randomUUID();
        Account account = accountService.createAccount(UUID.randomUUID(), AccountType.USER, "INR", 8000L);
        accountService.holdFunds(account.getId(), paymentId, 2500L, "INR");
        entityManager.flush();
        entityManager.clear();

        accountService.reverseDebit(account.getId(), paymentId);
        entityManager.flush();
        entityManager.clear();

        assertEquals(8000L, accountService.getAccount(account.getId()).account().getBalance());
        assertEquals(2500L, accountService.getAccount(account.getId()).activeHolds(), "The hold is untouched");
    }

    @Test
    @DisplayName("Hold rejection when balance is insufficient")
    void testHoldRejectionOnInsufficientBalance() {
        UUID ownerId = UUID.randomUUID();
        Account account = accountService.createAccount(ownerId, AccountType.USER, "INR", 1000L);
        entityManager.flush();

        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                accountService.holdFunds(account.getId(), UUID.randomUUID(), 1500L, "INR"));

        assertEquals(ErrorCode.INSUFFICIENT_FUNDS, ex.getCode());
    }

    @Test
    @DisplayName("Destination credit is applied once, survives retries, and reverses cleanly")
    void testCreditIsIdempotentAndReversible() {
        UUID paymentId = UUID.randomUUID();
        Account merchant = accountService.createAccount(UUID.randomUUID(), AccountType.MERCHANT, "INR", 0L);
        entityManager.flush();
        entityManager.clear();

        assertEquals(2500L, accountService.creditAccount(merchant.getId(), paymentId, 2500L, "INR").getBalance());
        entityManager.flush();
        entityManager.clear();

        // A retry (saga recovery) must not credit again
        assertEquals(2500L, accountService.creditAccount(merchant.getId(), paymentId, 2500L, "INR").getBalance());
        entityManager.flush();
        entityManager.clear();

        assertEquals(0L, accountService.reverseCredit(merchant.getId(), paymentId).getBalance());
        entityManager.flush();
        entityManager.clear();

        // A second reversal is a no-op, and a reversed credit cannot be re-applied
        assertEquals(0L, accountService.reverseCredit(merchant.getId(), paymentId).getBalance());
        PayFlowException ex = assertThrows(PayFlowException.class,
                () -> accountService.creditAccount(merchant.getId(), paymentId, 2500L, "INR"));
        assertEquals(ErrorCode.CONFLICT, ex.getCode());

        long credited = entityManager.getEntityManager()
                .createQuery("SELECT COUNT(o) FROM OutboxEvent o WHERE o.aggregateId = :id AND o.eventType = 'AccountCredited'", Long.class)
                .setParameter("id", merchant.getId().toString())
                .getSingleResult();
        assertEquals(1L, credited);
    }
}
