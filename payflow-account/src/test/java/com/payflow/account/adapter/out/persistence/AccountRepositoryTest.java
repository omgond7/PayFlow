package com.payflow.account.adapter.out.persistence;

import com.payflow.account.domain.Account;
import com.payflow.account.domain.AccountStatus;
import com.payflow.account.domain.AccountType;
import com.payflow.account.domain.Hold;
import com.payflow.account.domain.HoldStatus;
import com.payflow.account.port.AccountRepository;
import com.payflow.account.port.HoldRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import({JpaAccountRepository.class, JpaHoldRepository.class})
@TestPropertySource(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.generate-ddl=true"
})
public class AccountRepositoryTest {

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private HoldRepository holdRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("save persists account and findById retrieves it without locking")
    void testSaveAndFindById() {
        Account account = new Account(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AccountType.USER,
                "INR",
                5000L
        );

        Account saved = accountRepository.save(account);
        entityManager.flush();
        entityManager.clear();

        Optional<Account> found = accountRepository.findById(saved.getId());
        assertTrue(found.isPresent());
        assertEquals(5000L, found.get().getBalance());
        assertEquals(AccountType.USER, found.get().getAccountType());
        assertEquals(AccountStatus.ACTIVE, found.get().getStatus());
        assertEquals(1, found.get().getVersion());
    }

    @Test
    @DisplayName("findByIdForUpdate retrieves account with pessimistic write lock")
    void testFindByIdForUpdate() {
        Account account = new Account(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AccountType.USER,
                "INR",
                7500L
        );

        Account saved = accountRepository.save(account);
        entityManager.flush();
        entityManager.clear();

        Optional<Account> found = accountRepository.findByIdForUpdate(saved.getId());
        assertTrue(found.isPresent());
        assertEquals(7500L, found.get().getBalance());
        assertEquals(AccountType.USER, found.get().getAccountType());
        assertEquals(AccountStatus.ACTIVE, found.get().getStatus());
        assertEquals(1, found.get().getVersion());
    }

    @Test
    @DisplayName("findByOwnerIdAndCurrencyAndAccountType retrieves matching account")
    void testFindByOwnerIdAndCurrencyAndAccountType() {
        UUID ownerId = UUID.randomUUID();
        Account account = new Account(
                UUID.randomUUID(),
                ownerId,
                AccountType.MERCHANT,
                "USD",
                10000L
        );
        accountRepository.save(account);
        entityManager.flush();
        entityManager.clear();

        Optional<Account> found = accountRepository.findByOwnerIdAndCurrencyAndAccountType(
                ownerId, "USD", AccountType.MERCHANT
        );
        assertTrue(found.isPresent());
        assertEquals(10000L, found.get().getBalance());

        Optional<Account> notFound = accountRepository.findByOwnerIdAndCurrencyAndAccountType(
                ownerId, "INR", AccountType.MERCHANT
        );
        assertFalse(notFound.isPresent());
    }

    @Test
    @DisplayName("updateBalance succeeds and increments version when version matches (version-based CAS)")
    void testUpdateBalanceSuccess() {
        Account account = new Account(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AccountType.USER,
                "INR",
                1000L
        );
        accountRepository.save(account);
        entityManager.flush();
        entityManager.clear();

        int rows = accountRepository.updateBalance(account.getId(), 1500L, 1);
        assertEquals(1, rows, "Matching version CAS update must update 1 row");

        Account updated = accountRepository.findById(account.getId()).orElseThrow();
        assertEquals(1500L, updated.getBalance());
        assertEquals(2, updated.getVersion());
    }

    @Test
    @DisplayName("updateBalance fails and returns 0 when version does not match")
    void testUpdateBalanceFailsOnVersionMismatch() {
        Account account = new Account(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AccountType.USER,
                "INR",
                2000L
        );
        accountRepository.save(account);
        entityManager.flush();
        entityManager.clear();

        // Pass incorrect version = 99
        int rows = accountRepository.updateBalance(account.getId(), 2500L, 99);
        assertEquals(0, rows, "Mismatched version must fail CAS update and return 0");

        Account unchanged = accountRepository.findById(account.getId()).orElseThrow();
        assertEquals(2000L, unchanged.getBalance());
        assertEquals(1, unchanged.getVersion());
    }

    @Test
    @DisplayName("sumActiveHolds only sums ACTIVE holds that have not expired")
    void testSumActiveHoldsFilterCriteria() {
        UUID accountId = UUID.randomUUID();

        // 1. Active hold with future expiry (+500) -> SHOULD COUNT
        Hold activeFuture = new Hold(
                UUID.randomUUID(), accountId, UUID.randomUUID(), 500L,
                Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        holdRepository.save(activeFuture);

        // 2. Active hold with past expiry (+200) -> SHOULD NOT COUNT
        Hold activePast = new Hold(
                UUID.randomUUID(), accountId, UUID.randomUUID(), 200L,
                Instant.now().minus(5, ChronoUnit.MINUTES)
        );
        holdRepository.save(activePast);

        // 3. Captured hold (+300) -> SHOULD NOT COUNT
        Hold captured = new Hold(
                UUID.randomUUID(), accountId, UUID.randomUUID(), 300L,
                Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        captured.setStatus(HoldStatus.CAPTURED);
        holdRepository.save(captured);

        // 4. Released hold (+400) -> SHOULD NOT COUNT
        Hold released = new Hold(
                UUID.randomUUID(), accountId, UUID.randomUUID(), 400L,
                Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        released.setStatus(HoldStatus.RELEASED);
        holdRepository.save(released);

        // 5. Expired hold (+150) -> SHOULD NOT COUNT
        Hold expired = new Hold(
                UUID.randomUUID(), accountId, UUID.randomUUID(), 150L,
                Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        expired.setStatus(HoldStatus.EXPIRED);
        holdRepository.save(expired);

        entityManager.flush();
        entityManager.clear();

        long totalActive = holdRepository.sumActiveHolds(accountId);
        assertEquals(500L, totalActive, "Only non-expired ACTIVE holds must be included in sumActiveHolds");
    }

    @Test
    @DisplayName("HoldRepository updateStatus performs atomic status transition")
    void testHoldRepositoryUpdateStatus() {
        UUID accountId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Hold hold = new Hold(
                UUID.randomUUID(), accountId, paymentId, 750L,
                Instant.now().plus(15, ChronoUnit.MINUTES)
        );
        holdRepository.save(hold);
        entityManager.flush();
        entityManager.clear();

        // Successful transition: ACTIVE -> CAPTURED
        int rows = holdRepository.updateStatus(hold.getId(), HoldStatus.ACTIVE, HoldStatus.CAPTURED);
        assertEquals(1, rows);

        Hold updated = holdRepository.findById(hold.getId()).orElseThrow();
        assertEquals(HoldStatus.CAPTURED, updated.getStatus());

        // Failed transition: fromStatus was ACTIVE but current status is CAPTURED
        int failRows = holdRepository.updateStatus(hold.getId(), HoldStatus.ACTIVE, HoldStatus.RELEASED);
        assertEquals(0, failRows);
    }
}
