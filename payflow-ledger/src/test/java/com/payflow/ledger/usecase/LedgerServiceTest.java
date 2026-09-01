package com.payflow.ledger.usecase;

import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.OutboxWriter;
import com.payflow.ledger.domain.LedgerEntry;
import com.payflow.ledger.domain.LedgerTransaction;
import com.payflow.ledger.port.LedgerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class LedgerServiceTest {

    @Mock
    private LedgerRepository ledgerRepository;

    @Mock
    private OutboxWriter outboxWriter;

    private LedgerService ledgerService;

    private UUID paymentId;
    private UUID sourceAccountId;
    private UUID destAccountId;

    @BeforeEach
    void setUp() {
        ledgerService = new LedgerService(ledgerRepository, outboxWriter);
        paymentId = UUID.randomUUID();
        sourceAccountId = UUID.randomUUID();
        destAccountId = UUID.randomUUID();
    }

    @Test
    @DisplayName("postTransaction: successfully writes double-entry transaction and outbox event")
    void testPostTransaction_Success() {
        when(ledgerRepository.findByIdempotencyKey("idem-100")).thenReturn(Optional.empty());
        when(ledgerRepository.getBalanceForUpdate(sourceAccountId)).thenReturn(Optional.of(10000L));
        when(ledgerRepository.getBalanceForUpdate(destAccountId)).thenReturn(Optional.of(5000L));

        PostTransactionResult result = ledgerService.postTransaction(
                paymentId, sourceAccountId, destAccountId, 2000L, "INR", "idem-100", "Payment test"
        );

        assertNotNull(result);
        assertFalse(result.isIdempotentReplay());
        LedgerTransaction txn = result.transaction();
        assertEquals(paymentId, txn.getPaymentId());
        assertEquals("idem-100", txn.getIdempotencyKey());

        verify(ledgerRepository).createTransaction(any(LedgerTransaction.class), any());
        verify(outboxWriter).insertEvent(eq("ledger"), eq(txn.getId().toString()), eq("LedgerTransactionPosted"), any());
    }

    @Test
    @DisplayName("postTransaction: idempotent replay returns existing transaction without writing")
    void testPostTransaction_IdempotentReplay() {
        LedgerTransaction existing = new LedgerTransaction(UUID.randomUUID(), paymentId, "idem-100", "Existing");
        when(ledgerRepository.findByIdempotencyKey("idem-100")).thenReturn(Optional.of(existing));

        PostTransactionResult result = ledgerService.postTransaction(
                paymentId, sourceAccountId, destAccountId, 2000L, "INR", "idem-100", "Payment test"
        );

        assertTrue(result.isIdempotentReplay());
        assertEquals(existing, result.transaction());

        verify(ledgerRepository, never()).createTransaction(any(), any());
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("postTransaction: same source and dest account throws VALIDATION_ERROR")
    void testPostTransaction_SameAccount_Validation() {
        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                ledgerService.postTransaction(paymentId, sourceAccountId, sourceAccountId, 1000L, "INR", "key-1", "Self transfer"));

        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
    }

    @Test
    @DisplayName("reverseTransaction: successfully creates reversal with reverse:{key} pattern")
    void testReverseTransaction_Success() {
        String originalKey = "orig-key-42";
        String expectedReversalKey = "reverse:orig-key-42";
        UUID originalTxnId = UUID.randomUUID();

        LedgerTransaction originalTxn = new LedgerTransaction(originalTxnId, paymentId, originalKey, "Original");
        LedgerEntry entry1 = new LedgerEntry(originalTxnId, sourceAccountId, -2500L, "INR", 7500L);
        LedgerEntry entry2 = new LedgerEntry(originalTxnId, destAccountId, 2500L, "INR", 12500L);

        when(ledgerRepository.findByIdempotencyKey(expectedReversalKey)).thenReturn(Optional.empty());
        when(ledgerRepository.findByIdempotencyKey(originalKey)).thenReturn(Optional.of(originalTxn));
        when(ledgerRepository.findEntriesByTransactionId(originalTxnId)).thenReturn(List.of(entry1, entry2));
        when(ledgerRepository.getBalanceForUpdate(sourceAccountId)).thenReturn(Optional.of(7500L));
        when(ledgerRepository.getBalanceForUpdate(destAccountId)).thenReturn(Optional.of(12500L));

        PostTransactionResult result = ledgerService.reverseTransaction(paymentId, originalKey, "Compensation");

        assertNotNull(result);
        assertFalse(result.isIdempotentReplay());
        assertEquals(expectedReversalKey, result.transaction().getIdempotencyKey());

        verify(ledgerRepository).createTransaction(any(LedgerTransaction.class), any());
        verify(outboxWriter).insertEvent(eq("ledger"), eq(result.transaction().getId().toString()), eq("LedgerTransactionReversed"), any());
    }

    @Test
    @DisplayName("reverseTransaction: idempotent replay on duplicate reversal")
    void testReverseTransaction_IdempotentReplay() {
        String originalKey = "orig-key-42";
        String reversalKey = "reverse:orig-key-42";
        LedgerTransaction existingReversal = new LedgerTransaction(UUID.randomUUID(), paymentId, reversalKey, "Already reversed");

        when(ledgerRepository.findByIdempotencyKey(reversalKey)).thenReturn(Optional.of(existingReversal));

        PostTransactionResult result = ledgerService.reverseTransaction(paymentId, originalKey, "Compensation");

        assertTrue(result.isIdempotentReplay());
        assertEquals(existingReversal, result.transaction());

        verify(ledgerRepository, never()).createTransaction(any(), any());
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("getEntries: retrieves entries with limit")
    void testGetEntries() {
        LedgerEntry entry = new LedgerEntry(UUID.randomUUID(), sourceAccountId, -1000L, "INR", 9000L);
        when(ledgerRepository.findEntriesByAccountId(sourceAccountId, 10)).thenReturn(List.of(entry));

        List<LedgerEntry> entries = ledgerService.getEntries(sourceAccountId, 10);
        assertEquals(1, entries.size());
        assertEquals(-1000L, entries.get(0).getAmount());
    }

    @Test
    @DisplayName("getBalanceAtTime: returns historical balance")
    void testGetBalanceAtTime() {
        Instant past = Instant.now().minusSeconds(3600);
        when(ledgerRepository.getBalanceAtTime(sourceAccountId, past)).thenReturn(Optional.of(15000L));

        Optional<Long> balance = ledgerService.getBalanceAtTime(sourceAccountId, past);
        assertTrue(balance.isPresent());
        assertEquals(15000L, balance.get());
    }
}
