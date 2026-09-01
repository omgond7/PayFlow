package com.payflow.ledger.domain;

import com.payflow.ledger.port.LedgerRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DoubleEntryFactoryTest {

    @Nested
    @DisplayName("DoubleEntryFactory Invariant & Balance Tests")
    class InvariantTests {

        @Test
        @DisplayName("1. Standard 2-Leg Transfer: createDoubleEntry produces debit and credit entries summing to exactly 0")
        void testCreateDoubleEntryProducesBalancedPair() {
            UUID txnId = UUID.randomUUID();
            UUID sourceAccountId = UUID.randomUUID();
            UUID destAccountId = UUID.randomUUID();
            long amount = 5000L;
            String currency = "INR";
            long sourceBalanceAfter = 15000L;
            long destBalanceAfter = 25000L;

            List<LedgerEntry> entries = DoubleEntryFactory.createDoubleEntry(
                    txnId,
                    sourceAccountId,
                    destAccountId,
                    amount,
                    currency,
                    sourceBalanceAfter,
                    destBalanceAfter
            );

            assertNotNull(entries);
            assertEquals(2, entries.size(), "Must produce exactly two ledger entries (debit and credit)");

            // Debit entry (source account)
            LedgerEntry debitEntry = entries.get(0);
            assertEquals(txnId, debitEntry.getTransactionId());
            assertEquals(sourceAccountId, debitEntry.getAccountId());
            assertEquals(-5000L, debitEntry.getAmount());
            assertEquals(currency, debitEntry.getCurrency());
            assertEquals(sourceBalanceAfter, debitEntry.getBalanceAfter());

            // Credit entry (destination account)
            LedgerEntry creditEntry = entries.get(1);
            assertEquals(txnId, creditEntry.getTransactionId());
            assertEquals(destAccountId, creditEntry.getAccountId());
            assertEquals(5000L, creditEntry.getAmount());
            assertEquals(currency, creditEntry.getCurrency());
            assertEquals(destBalanceAfter, creditEntry.getBalanceAfter());

            // Verify zero sum invariant: sum(amount) == 0
            long sum = entries.stream().mapToLong(LedgerEntry::getAmount).sum();
            assertEquals(0L, sum, "Double-entry entries must sum to exactly zero");
        }

        @Test
        @DisplayName("2. 3-Way Split Entry (Platform Fee): User -1000, Merchant +950, Platform +50 sums to 0")
        void testThreeWaySplitEntryValidation() {
            UUID txnId = UUID.randomUUID();
            UUID customerId = UUID.randomUUID();
            UUID merchantId = UUID.randomUUID();
            UUID platformFeeId = UUID.randomUUID();

            List<LedgerEntry> threeWayEntries = List.of(
                    new LedgerEntry(txnId, customerId, -1000L, "INR", 9000L),
                    new LedgerEntry(txnId, merchantId, 950L, "INR", 1950L),
                    new LedgerEntry(txnId, platformFeeId, 50L, "INR", 550L)
            );

            // Validates without exception
            DoubleEntryFactory.validate(threeWayEntries);

            long sum = threeWayEntries.stream().mapToLong(LedgerEntry::getAmount).sum();
            assertEquals(0L, sum, "Three-way split entries must sum to 0");
        }

        @Test
        @DisplayName("3. 4-Way Multi-Party Entry: Debits -5000, -3000 match Credits +6000, +2000 summing to 0")
        void testFourWayMultiPartyEntryValidation() {
            UUID txnId = UUID.randomUUID();
            List<LedgerEntry> fourWayEntries = List.of(
                    new LedgerEntry(txnId, UUID.randomUUID(), -5000L, "USD", 5000L),
                    new LedgerEntry(txnId, UUID.randomUUID(), -3000L, "USD", 7000L),
                    new LedgerEntry(txnId, UUID.randomUUID(), 6000L, "USD", 16000L),
                    new LedgerEntry(txnId, UUID.randomUUID(), 2000L, "USD", 12000L)
            );

            DoubleEntryFactory.validate(fourWayEntries);

            long sum = fourWayEntries.stream().mapToLong(LedgerEntry::getAmount).sum();
            assertEquals(0L, sum, "4-way entries must sum to exactly 0");
        }

        @Test
        @DisplayName("4. Boundary Test: Very large values summing to 0 without overflow")
        void testLargeValuesSumToZero() {
            UUID txnId = UUID.randomUUID();
            long largeAmount = 500_000_000_000L; // 500 Billion paise / cents

            List<LedgerEntry> entries = DoubleEntryFactory.createDoubleEntry(
                    txnId,
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    largeAmount,
                    "INR",
                    1_000_000_000_000L,
                    2_000_000_000_000L
            );

            DoubleEntryFactory.validate(entries);
            long sum = entries.stream().mapToLong(LedgerEntry::getAmount).sum();
            assertEquals(0L, sum);
        }

        @Test
        @DisplayName("5. Unbalanced Entries: sum != 0 throws IllegalArgumentException")
        void testValidateThrowsForUnbalancedEntries() {
            UUID txnId = UUID.randomUUID();

            // Case A: Net negative imbalance (-1000 + 500 = -500)
            List<LedgerEntry> underCredited = List.of(
                    new LedgerEntry(txnId, UUID.randomUUID(), -1000L, "INR", 9000L),
                    new LedgerEntry(txnId, UUID.randomUUID(), 500L, "INR", 10500L)
            );

            IllegalArgumentException ex1 = assertThrows(
                    IllegalArgumentException.class,
                    () -> DoubleEntryFactory.validate(underCredited)
            );
            assertTrue(ex1.getMessage().contains("must equal 0"));

            // Case B: Net positive imbalance (-1000 + 1500 = +500)
            List<LedgerEntry> overCredited = List.of(
                    new LedgerEntry(txnId, UUID.randomUUID(), -1000L, "INR", 9000L),
                    new LedgerEntry(txnId, UUID.randomUUID(), 1500L, "INR", 11500L)
            );

            IllegalArgumentException ex2 = assertThrows(
                    IllegalArgumentException.class,
                    () -> DoubleEntryFactory.validate(overCredited)
            );
            assertTrue(ex2.getMessage().contains("must equal 0"));
        }

        @ParameterizedTest
        @ValueSource(longs = {0L, -1L, -500L, -1000000L})
        @DisplayName("6. Non-positive transfer amounts in createDoubleEntry throw IllegalArgumentException")
        void testCreateDoubleEntryThrowsForNonPositiveAmount(long nonPositiveAmount) {
            UUID txnId = UUID.randomUUID();
            UUID src = UUID.randomUUID();
            UUID dest = UUID.randomUUID();

            IllegalArgumentException ex = assertThrows(
                    IllegalArgumentException.class,
                    () -> DoubleEntryFactory.createDoubleEntry(txnId, src, dest, nonPositiveAmount, "INR", 100L, 100L)
            );
            assertTrue(ex.getMessage().contains("must be strictly positive"));
        }

        @Test
        @DisplayName("7. Null or empty entries list in validate throws IllegalArgumentException")
        void testValidateThrowsForNullOrEmpty() {
            assertThrows(IllegalArgumentException.class, () -> DoubleEntryFactory.validate(null));
            assertThrows(IllegalArgumentException.class, () -> DoubleEntryFactory.validate(List.of()));
        }

        @Test
        @DisplayName("8. List containing null LedgerEntry elements throws IllegalArgumentException")
        void testValidateThrowsForNullEntryElement() {
            UUID txnId = UUID.randomUUID();
            List<LedgerEntry> entriesWithNull = new ArrayList<>();
            entriesWithNull.add(new LedgerEntry(txnId, UUID.randomUUID(), -100L, "INR", 900L));
            entriesWithNull.add(null);

            IllegalArgumentException ex = assertThrows(
                    IllegalArgumentException.class,
                    () -> DoubleEntryFactory.validate(entriesWithNull)
            );
            assertTrue(ex.getMessage().contains("cannot be null"));
        }
    }

    @Nested
    @DisplayName("Ledger Entities & Port Contracts")
    class EntityAndPortTests {

        @Test
        @DisplayName("9. LedgerEntry entity field mapping and getters")
        void testLedgerEntryEntity() {
            UUID txnId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            long amount = 7500L;
            String currency = "EUR";
            long balanceAfter = 17500L;

            LedgerEntry entry = new LedgerEntry(txnId, accountId, amount, currency, balanceAfter);

            assertNull(entry.getId(), "Entity ID is null prior to JPA persistence");
            assertEquals(txnId, entry.getTransactionId());
            assertEquals(accountId, entry.getAccountId());
            assertEquals(amount, entry.getAmount());
            assertEquals(currency, entry.getCurrency());
            assertEquals(balanceAfter, entry.getBalanceAfter());
            assertNotNull(entry.getCreatedAt());
            assertTrue(entry.toString().contains(currency));
        }

        @Test
        @DisplayName("10. LedgerTransaction entity properties and lifecycle")
        void testLedgerTransactionEntity() {
            UUID id = UUID.randomUUID();
            UUID paymentId = UUID.randomUUID();
            String idempotencyKey = "txn-idem-123";
            String description = "Transfer payment";

            LedgerTransaction txn = new LedgerTransaction(id, paymentId, idempotencyKey, description);
            assertEquals(id, txn.getId());
            assertEquals(paymentId, txn.getPaymentId());
            assertEquals(idempotencyKey, txn.getIdempotencyKey());
            assertEquals(description, txn.getDescription());
            assertNotNull(txn.getCreatedAt());
            assertTrue(txn.toString().contains(idempotencyKey));
        }

        @Test
        @DisplayName("11. LedgerRepository port interface method signatures")
        void testLedgerRepositoryPortSignatures() throws NoSuchMethodException {
            Class<LedgerRepository> clazz = LedgerRepository.class;
            assertTrue(clazz.isInterface());

            Method createTxn = clazz.getMethod("createTransaction", LedgerTransaction.class, List.class);
            assertNotNull(createTxn);

            Method findById = clazz.getMethod("findById", UUID.class);
            assertEquals(Optional.class, findById.getReturnType());

            Method findByIdempotencyKey = clazz.getMethod("findByIdempotencyKey", String.class);
            assertEquals(Optional.class, findByIdempotencyKey.getReturnType());

            Method findEntries = clazz.getMethod("findEntriesByAccountId", UUID.class, int.class);
            assertEquals(List.class, findEntries.getReturnType());

            Method getBalanceAtTime = clazz.getMethod("getBalanceAtTime", UUID.class, Instant.class);
            assertEquals(Optional.class, getBalanceAtTime.getReturnType());
        }
    }
}
