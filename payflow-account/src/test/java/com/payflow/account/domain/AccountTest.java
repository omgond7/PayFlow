package com.payflow.account.domain;

import com.payflow.account.port.AccountRepository;
import com.payflow.account.port.HoldRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AccountTest {

    @Nested
    @DisplayName("Available Balance & CanDebit Edge Cases (Task 39)")
    class AvailableBalanceAndDebitTests {

        @Test
        @DisplayName("1. Acceptance Criteria Edge Case: balance=100, holds=100, debit=1 -> availableBalance=0, canDebit=false")
        void testEdgeCaseBalance100Holds100Debit1() {
            Account account = new Account(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    AccountType.USER,
                    "INR",
                    100L
            );

            long activeHolds = 100L;
            assertEquals(0L, account.availableBalance(activeHolds), "availableBalance must be 0 when balance == holds");
            assertFalse(account.canDebit(1L, activeHolds), "canDebit(1, 100) on balance 100 must return false");
        }

        @Test
        @DisplayName("2. Exact Boundary Match: balance=100, holds=50, debit=50 -> availableBalance=50, canDebit=true")
        void testExactBoundaryMatch() {
            Account account = new Account(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    AccountType.USER,
                    "INR",
                    100L
            );

            long activeHolds = 50L;
            assertEquals(50L, account.availableBalance(activeHolds));
            assertTrue(account.canDebit(50L, activeHolds), "canDebit(50, 50) on balance 100 must return true (exact match)");
            assertFalse(account.canDebit(51L, activeHolds), "canDebit(51, 50) on balance 100 must return false (1 over available)");
        }

        @Test
        @DisplayName("3. Zero Balance and Zero Holds: balance=0, holds=0 -> availableBalance=0")
        void testZeroBalanceAndZeroHolds() {
            Account account = new Account(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    AccountType.USER,
                    "INR",
                    0L
            );

            assertEquals(0L, account.availableBalance(0L));
            assertTrue(account.canDebit(0L, 0L), "canDebit(0, 0) on balance 0 is true");
            assertFalse(account.canDebit(1L, 0L), "canDebit(1, 0) on balance 0 is false");
        }

        @Test
        @DisplayName("4. Over-Held Account: balance=50, holds=100 -> availableBalance=-50, canDebit=false")
        void testOverHeldAccountNegativeAvailableBalance() {
            Account account = new Account(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    AccountType.USER,
                    "INR",
                    50L
            );

            long activeHolds = 100L;
            assertEquals(-50L, account.availableBalance(activeHolds), "availableBalance is negative when holds exceed balance");
            assertFalse(account.canDebit(1L, activeHolds), "canDebit must be false when available balance is negative");
        }

        @ParameterizedTest
        @EnumSource(value = AccountStatus.class, names = {"SUSPENDED", "CLOSED"})
        @DisplayName("5. Non-Active Account Status: SUSPENDED or CLOSED accounts cannot debit regardless of large balance")
        void testNonActiveAccountStatusesCannotDebit(AccountStatus nonActiveStatus) {
            Account account = new Account(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    AccountType.USER,
                    "INR",
                    1_000_000L
            );
            account.setStatus(nonActiveStatus);

            assertEquals(1_000_000L, account.availableBalance(0L));
            assertFalse(account.canDebit(100L, 0L), "Non-active account (" + nonActiveStatus + ") must return false for canDebit");
        }

        @Test
        @DisplayName("6. Standard Sufficient Balance: balance=200, holds=50, debit=100 -> availableBalance=150, canDebit=true")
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
    }

    @Nested
    @DisplayName("Balance Mutation & Constraints")
    class MutationTests {

        @Test
        @DisplayName("7. Credit and Debit operations mutate balance accurately")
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
        @DisplayName("8. Credit and Debit reject negative amounts with IllegalArgumentException")
        void testCreditAndDebitRejectNegativeAmounts() {
            Account account = new Account(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    AccountType.USER,
                    "INR",
                    500L
            );

            assertThrows(IllegalArgumentException.class, () -> account.credit(-50L));
            assertThrows(IllegalArgumentException.class, () -> account.debit(-50L));
        }
    }

    @Nested
    @DisplayName("Hold Entity Lifecycle & Expiry Invariants")
    class HoldTests {

        @Test
        @DisplayName("9. Hold entity lifecycle and state transitions")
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
            assertFalse(hold.isActive());

            // Expire hold
            hold.expire();
            assertEquals(HoldStatus.EXPIRED, hold.getStatus());
            assertFalse(hold.isActive());
        }

        @Test
        @DisplayName("10. Hold isExpired returns true when expiry timestamp has elapsed")
        void testHoldIsExpiredWhenPast() {
            Instant pastExpiry = Instant.now().minus(1, ChronoUnit.MINUTES);
            Hold expiredHold = new Hold(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 100L, pastExpiry);
            assertTrue(expiredHold.isExpired());
            assertFalse(expiredHold.isActive());
        }
    }

    @Nested
    @DisplayName("Entity Lifecycle Callbacks & Port Contracts")
    class EntityAndPortTests {

        @Test
        @DisplayName("11. Account JPA pre-persist lifecycle defaults and equality")
        void testAccountLifecycleAndEquality() {
            Account account = new Account();
            assertNull(account.getId());

            account.onCreate();
            assertNotNull(account.getId());
            assertNotNull(account.getCreatedAt());
            assertNotNull(account.getUpdatedAt());
            assertEquals(AccountStatus.ACTIVE, account.getStatus());
            assertEquals(AccountType.USER, account.getAccountType());
            assertEquals("INR", account.getCurrency());

            account.onUpdate();
            assertNotNull(account.getUpdatedAt());

            // Equality based on ID
            Account sameId = new Account();
            sameId.setId(account.getId());
            assertEquals(account, sameId);
            assertEquals(account.hashCode(), sameId.hashCode());

            Account differentId = new Account();
            differentId.setId(UUID.randomUUID());
            assertNotEquals(account, differentId);
        }

        @Test
        @DisplayName("12. AccountRepository and HoldRepository port signatures")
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
}
