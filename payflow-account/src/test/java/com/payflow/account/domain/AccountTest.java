package com.payflow.account.domain;

import com.payflow.account.port.AccountRepository;
import com.payflow.account.port.HoldRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AccountTest {

    @Test
    @DisplayName("canDebit(100, 50) with balance 200 returns true (available 150 >= 100)")
    void testCanDebitSufficientBalance() {
        Account account = new Account(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AccountType.USER,
                "INR",
                200L
        );

        long activeHolds = 50L;
        assertEquals(150L, account.availableBalance(activeHolds));
        assertTrue(account.canDebit(100L, activeHolds), "canDebit(100, 50) with balance 200 must return true");
    }

    @Test
    @DisplayName("canDebit(200, 50) with balance 200 returns false (available 150 < 200)")
    void testCanDebitInsufficientAvailableBalanceDueToActiveHolds() {
        Account account = new Account(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AccountType.USER,
                "INR",
                200L
        );

        long activeHolds = 50L;
        assertEquals(150L, account.availableBalance(activeHolds));
        assertFalse(account.canDebit(200L, activeHolds), "canDebit(200, 50) with balance 200 must return false");
    }

    @Test
    @DisplayName("canDebit returns false when account is not in ACTIVE state")
    void testCanDebitWhenAccountSuspendedOrClosed() {
        Account account = new Account(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AccountType.USER,
                "INR",
                1000L
        );
        account.setStatus(AccountStatus.SUSPENDED);
        assertFalse(account.canDebit(100L, 0L), "Suspended account cannot debit");

        account.setStatus(AccountStatus.CLOSED);
        assertFalse(account.canDebit(100L, 0L), "Closed account cannot debit");
    }

    @Test
    @DisplayName("Credit and Debit operations mutate balance accurately")
    void testCreditAndDebit() {
        Account account = new Account(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AccountType.USER,
                "INR",
                500L
        );

        account.credit(200L);
        assertEquals(700L, account.getBalance());

        account.debit(300L);
        assertEquals(400L, account.getBalance());
    }

    @Test
    @DisplayName("Hold entity lifecycle and state transitions")
    void testHoldLifecycle() {
        UUID accountId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Instant futureExpiry = Instant.now().plus(15, ChronoUnit.MINUTES);

        Hold hold = new Hold(UUID.randomUUID(), accountId, paymentId, 150L, futureExpiry);
        assertEquals(HoldStatus.ACTIVE, hold.getStatus());
        assertFalse(hold.isExpired());
        assertTrue(hold.isActive());

        // Capture hold
        hold.capture();
        assertEquals(HoldStatus.CAPTURED, hold.getStatus());
        assertFalse(hold.isActive());

        // Release hold
        hold.release();
        assertEquals(HoldStatus.RELEASED, hold.getStatus());

        // Expire hold
        hold.expire();
        assertEquals(HoldStatus.EXPIRED, hold.getStatus());
    }

    @Test
    @DisplayName("Hold isExpired returns true when expiry timestamp has elapsed")
    void testHoldIsExpiredWhenPast() {
        Instant pastExpiry = Instant.now().minus(1, ChronoUnit.MINUTES);
        Hold expiredHold = new Hold(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 100L, pastExpiry);
        assertTrue(expiredHold.isExpired());
        assertFalse(expiredHold.isActive());
    }

    @Test
    @DisplayName("AccountRepository and HoldRepository port signatures")
    void testPortInterfaceSignatures() throws NoSuchMethodException {
        // AccountRepository
        Method saveAcc = AccountRepository.class.getMethod("save", Account.class);
        assertNotNull(saveAcc);
        Method findByIdAcc = AccountRepository.class.getMethod("findById", UUID.class);
        assertNotNull(findByIdAcc);
        Method findByIdForUpdate = AccountRepository.class.getMethod("findByIdForUpdate", UUID.class);
        assertNotNull(findByIdForUpdate);
        Method updateBalance = AccountRepository.class.getMethod("updateBalance", UUID.class, long.class, int.class);
        assertNotNull(updateBalance);

        // HoldRepository
        Method saveHold = HoldRepository.class.getMethod("save", Hold.class);
        assertNotNull(saveHold);
        Method findByPaymentIdAndStatus = HoldRepository.class.getMethod("findByPaymentIdAndStatus", UUID.class, HoldStatus.class);
        assertNotNull(findByPaymentIdAndStatus);
        Method sumActiveHolds = HoldRepository.class.getMethod("sumActiveHolds", UUID.class);
        assertNotNull(sumActiveHolds);
        Method updateStatus = HoldRepository.class.getMethod("updateStatus", UUID.class, HoldStatus.class, HoldStatus.class);
        assertNotNull(updateStatus);
    }
}
