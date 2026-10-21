package com.payflow.account.usecase;

import com.payflow.account.domain.Account;
import com.payflow.account.domain.AccountStatus;
import com.payflow.account.domain.AccountType;
import com.payflow.account.domain.Hold;
import com.payflow.account.domain.CreditStatus;
import com.payflow.account.domain.HoldStatus;
import com.payflow.account.domain.PaymentCredit;
import com.payflow.account.port.AccountRepository;
import com.payflow.account.port.HoldRepository;
import com.payflow.account.port.PaymentCreditRepository;
import com.payflow.common.error.ErrorCode;
import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.OutboxWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private HoldRepository holdRepository;

    @Mock
    private OutboxWriter outboxWriter;

    @Mock
    private PaymentCreditRepository paymentCreditRepository;

    private AccountService accountService;

    private UUID accountId;
    private UUID ownerId;
    private UUID paymentId;

    @BeforeEach
    void setUp() {
        accountService = new AccountService(accountRepository, holdRepository, outboxWriter, paymentCreditRepository);
        // Default: the payment has no hold in any status. Tests stub the status they care about,
        // and a later, more specific stub wins over this one.
        lenient().when(holdRepository.findByPaymentIdAndStatus(any(), any())).thenReturn(Optional.empty());
        accountId = UUID.randomUUID();
        ownerId = UUID.randomUUID();
        paymentId = UUID.randomUUID();
    }

    @Test
    @DisplayName("createAccount: successfully creates an account and emits outbox event")
    void testCreateAccount_Success() {
        when(accountRepository.findByOwnerIdAndCurrencyAndAccountType(ownerId, "INR", AccountType.USER))
                .thenReturn(Optional.empty());
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Account result = accountService.createAccount(ownerId, AccountType.USER, "INR", 10000);

        assertNotNull(result);
        assertEquals(ownerId, result.getOwnerId());
        assertEquals("INR", result.getCurrency());
        assertEquals(10000, result.getBalance());
        assertEquals(AccountType.USER, result.getAccountType());
        assertEquals(AccountStatus.ACTIVE, result.getStatus());

        verify(accountRepository).save(any(Account.class));
        verify(outboxWriter).insertEvent(eq("account"), eq(result.getId().toString()), eq("AccountCreated"), any());
    }

    @Test
    @DisplayName("createAccount: throws conflict if account already exists for owner, currency, and type")
    void testCreateAccount_DuplicateConflict() {
        Account existing = new Account(accountId, ownerId, AccountType.USER, "INR", 5000);
        when(accountRepository.findByOwnerIdAndCurrencyAndAccountType(ownerId, "INR", AccountType.USER))
                .thenReturn(Optional.of(existing));

        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                accountService.createAccount(ownerId, AccountType.USER, "INR", 10000));

        assertEquals(ErrorCode.CONFLICT, ex.getCode());
        verify(accountRepository, never()).save(any());
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("createAccount: throws validation error on invalid input")
    void testCreateAccount_ValidationErrors() {
        assertThrows(PayFlowException.class, () ->
                accountService.createAccount(null, AccountType.USER, "INR", 1000));

        assertThrows(PayFlowException.class, () ->
                accountService.createAccount(ownerId, AccountType.USER, "INVALID", 1000));

        assertThrows(PayFlowException.class, () ->
                accountService.createAccount(ownerId, AccountType.USER, "INR", -100));
    }

    @Test
    @DisplayName("getAccount: returns account with correct available balance and active holds")
    void testGetAccount_Success() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 20000);
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.sumActiveHolds(accountId)).thenReturn(5000L);

        AccountWithBalance result = accountService.getAccount(accountId);

        assertNotNull(result);
        assertEquals(20000L, result.account().getBalance());
        assertEquals(5000L, result.activeHolds());
        assertEquals(15000L, result.availableBalance());
    }

    @Test
    @DisplayName("getAccount: throws NOT_FOUND when account is missing")
    void testGetAccount_NotFound() {
        when(accountRepository.findById(accountId)).thenReturn(Optional.empty());

        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                accountService.getAccount(accountId));

        assertEquals(ErrorCode.NOT_FOUND, ex.getCode());
    }

    @Test
    @DisplayName("holdFunds: successfully reserves funds when balance is sufficient")
    void testHoldFunds_Success() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 10000);
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.empty());
        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.sumActiveHolds(accountId)).thenReturn(2000L);
        when(holdRepository.save(any(Hold.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Hold hold = accountService.holdFunds(accountId, paymentId, 3000L, "INR", Duration.ofMinutes(10));

        assertNotNull(hold);
        assertEquals(accountId, hold.getAccountId());
        assertEquals(paymentId, hold.getPaymentId());
        assertEquals(3000L, hold.getAmount());
        assertEquals(HoldStatus.ACTIVE, hold.getStatus());

        verify(holdRepository).save(any(Hold.class));
        verify(outboxWriter).insertEvent(eq("account"), eq(accountId.toString()), eq("FundsHeld"), any());
    }

    @Test
    @DisplayName("holdFunds: returns existing hold on idempotent replay")
    void testHoldFunds_IdempotentReplay() {
        Hold existingHold = new Hold(UUID.randomUUID(), accountId, paymentId, 3000L, Instant.now().plusSeconds(300));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.of(existingHold));

        Hold result = accountService.holdFunds(accountId, paymentId, 3000L, "INR");

        assertEquals(existingHold, result);
        verify(accountRepository, never()).findByIdForUpdate(any());
        verify(holdRepository, never()).save(any());
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("holdFunds: throws INSUFFICIENT_FUNDS when available balance is too low")
    void testHoldFunds_InsufficientFunds() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 10000);
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.empty());
        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.sumActiveHolds(accountId)).thenReturn(8000L); // 2000 available

        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                accountService.holdFunds(accountId, paymentId, 3000L, "INR"));

        assertEquals(ErrorCode.INSUFFICIENT_FUNDS, ex.getCode());
        verify(holdRepository, never()).save(any());
    }

    @Test
    @DisplayName("holdFunds: throws CONFLICT when account is not active")
    void testHoldFunds_InactiveAccount() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 10000);
        account.setStatus(AccountStatus.SUSPENDED);
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.empty());
        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));

        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                accountService.holdFunds(accountId, paymentId, 1000L, "INR"));

        assertEquals(ErrorCode.CONFLICT, ex.getCode());
    }

    @Test
    @DisplayName("holdFunds: throws VALIDATION_ERROR on currency mismatch")
    void testHoldFunds_CurrencyMismatch() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 10000);
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.empty());
        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));

        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                accountService.holdFunds(accountId, paymentId, 1000L, "USD"));

        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
    }

    @Test
    @DisplayName("releaseFunds: successfully releases hold and emits outbox event")
    void testReleaseFunds_Success() {
        Hold hold = new Hold(UUID.randomUUID(), accountId, paymentId, 2500L, Instant.now().plusSeconds(600));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.of(hold));

        boolean released = accountService.releaseFunds(accountId, paymentId);

        assertTrue(released);
        assertEquals(HoldStatus.RELEASED, hold.getStatus());
        verify(holdRepository).save(hold);
        verify(outboxWriter).insertEvent(eq("account"), eq(accountId.toString()), eq("FundsReleased"), any());
    }

    @Test
    @DisplayName("releaseFunds: returns false when no active hold is found")
    void testReleaseFunds_NoActiveHold() {
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.empty());

        boolean released = accountService.releaseFunds(accountId, paymentId);

        assertFalse(released);
        verify(holdRepository, never()).save(any());
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("debitAccount: captures active hold and decrements balance in transaction")
    void testDebitAccount_WithActiveHold_Success() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 10000);
        Hold hold = new Hold(UUID.randomUUID(), accountId, paymentId, 3000L, Instant.now().plusSeconds(600));

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.CAPTURED)).thenReturn(Optional.empty());
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.of(hold));
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Account updated = accountService.debitAccount(accountId, paymentId, 3000L, "INR");

        assertEquals(7000L, updated.getBalance());
        assertEquals(HoldStatus.CAPTURED, hold.getStatus());

        verify(holdRepository).save(hold);
        verify(accountRepository).save(account);
        verify(outboxWriter).insertEvent(eq("account"), eq(accountId.toString()), eq("AccountDebited"), any());
    }

    @Test
    @DisplayName("debitAccount: returns account idempotently when hold was already captured")
    void testDebitAccount_AlreadyCaptured_Idempotent() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 7000);
        Hold capturedHold = new Hold(UUID.randomUUID(), accountId, paymentId, 3000L, Instant.now());
        capturedHold.setStatus(HoldStatus.CAPTURED);

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.CAPTURED)).thenReturn(Optional.of(capturedHold));

        Account result = accountService.debitAccount(accountId, paymentId, 3000L, "INR");

        assertEquals(7000L, result.getBalance());
        verify(accountRepository, never()).save(any());
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("debitAccount: direct debit without prior hold succeeds when funds are available")
    void testDebitAccount_DirectDebit_Success() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 10000);

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.CAPTURED)).thenReturn(Optional.empty());
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.empty());
        when(holdRepository.sumActiveHolds(accountId)).thenReturn(2000L);
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Account updated = accountService.debitAccount(accountId, paymentId, 4000L, "INR");

        assertEquals(6000L, updated.getBalance());
        verify(accountRepository).save(account);
        verify(outboxWriter).insertEvent(eq("account"), eq(accountId.toString()), eq("AccountDebited"), any());
    }

    @Test
    @DisplayName("debitAccount: direct debit throws INSUFFICIENT_FUNDS when funds are low")
    void testDebitAccount_DirectDebit_InsufficientFunds() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 5000);

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.CAPTURED)).thenReturn(Optional.empty());
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.empty());
        when(holdRepository.sumActiveHolds(accountId)).thenReturn(3000L); // 2000 available

        PayFlowException ex = assertThrows(PayFlowException.class, () ->
                accountService.debitAccount(accountId, paymentId, 4000L, "INR"));

        assertEquals(ErrorCode.INSUFFICIENT_FUNDS, ex.getCode());
    }

    private Hold capturedHold(long amount) {
        Hold hold = new Hold(null, accountId, paymentId, amount, Instant.now().plus(Duration.ofMinutes(15)));
        hold.capture();
        return hold;
    }

    @Test
    @DisplayName("reverseDebit: refunds the captured amount once, releases the hold and emits DebitReversed")
    void testReverseDebit_Success() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 7000);
        Hold hold = capturedHold(3000L);

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.CAPTURED)).thenReturn(Optional.of(hold));
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Account updated = accountService.reverseDebit(accountId, paymentId);

        assertEquals(10000L, updated.getBalance());
        assertEquals(HoldStatus.RELEASED, hold.getStatus(), "The released hold is the record that the refund happened");
        verify(holdRepository).save(hold);
        verify(outboxWriter).insertEvent(eq("account"), eq(accountId.toString()), eq("DebitReversed"), any());
    }

    @Test
    @DisplayName("reverseDebit: a retry after the refund (hold already RELEASED) does not refund again")
    void testReverseDebit_IdempotentOnRetry() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 10000);
        Hold released = capturedHold(3000L);
        released.release();

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.RELEASED)).thenReturn(Optional.of(released));

        Account result = accountService.reverseDebit(accountId, paymentId);

        assertEquals(10000L, result.getBalance(), "A second reversal must not credit the account again");
        verify(accountRepository, never()).save(any(Account.class));
        verify(holdRepository, never()).save(any(Hold.class));
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("reverseDebit: an ACTIVE hold means nothing was debited, so nothing is refunded")
    void testReverseDebit_ActiveHoldIsNoOp() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 7000);
        Hold active = new Hold(null, accountId, paymentId, 3000L, Instant.now().plus(Duration.ofMinutes(15)));

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE)).thenReturn(Optional.of(active));

        Account result = accountService.reverseDebit(accountId, paymentId);

        assertEquals(7000L, result.getBalance(), "Crediting an undebited account would create money");
        assertEquals(HoldStatus.ACTIVE, active.getStatus());
        verify(accountRepository, never()).save(any(Account.class));
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("reverseDebit: NOT_FOUND when the payment has no hold, since the amount cannot be determined")
    void testReverseDebit_NoHold() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 7000);
        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));

        PayFlowException ex = assertThrows(PayFlowException.class,
                () -> accountService.reverseDebit(accountId, paymentId));

        assertEquals(ErrorCode.NOT_FOUND, ex.getCode());
        assertEquals(7000L, account.getBalance());
    }

    @Test
    @DisplayName("reverseDebit: rejects a hold that belongs to a different account")
    void testReverseDebit_HoldBelongsToOtherAccount() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 7000);
        Hold otherAccountsHold = new Hold(null, UUID.randomUUID(), paymentId, 3000L, Instant.now().plus(Duration.ofMinutes(15)));
        otherAccountsHold.capture();

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.CAPTURED)).thenReturn(Optional.of(otherAccountsHold));

        PayFlowException ex = assertThrows(PayFlowException.class,
                () -> accountService.reverseDebit(accountId, paymentId));

        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
        assertEquals(7000L, account.getBalance());
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    @DisplayName("debitAccount: refuses a late retry once the payment's hold was released, so a reversed debit is not re-taken")
    void testDebitAccount_RefusedAfterHoldReleased() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 10000);
        Hold released = capturedHold(3000L);
        released.release();

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.RELEASED)).thenReturn(Optional.of(released));

        PayFlowException ex = assertThrows(PayFlowException.class,
                () -> accountService.debitAccount(accountId, paymentId, 3000L, "INR"));

        assertEquals(ErrorCode.CONFLICT, ex.getCode());
        assertEquals(10000L, account.getBalance());
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    @DisplayName("creditAccount: credits destination account, records the credit and emits AccountCredited")
    void testCreditAccount_Success() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 5000);

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(paymentCreditRepository.findByPaymentId(paymentId)).thenReturn(Optional.empty());
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Account updated = accountService.creditAccount(accountId, paymentId, 2500L, "INR");

        assertEquals(7500L, updated.getBalance());
        verify(accountRepository).save(account);
        verify(paymentCreditRepository).save(any(PaymentCredit.class));
        verify(outboxWriter).insertEvent(eq("account"), eq(accountId.toString()), eq("AccountCredited"), any());
    }

    @Test
    @DisplayName("creditAccount: a repeat for an already applied credit does not credit twice")
    void testCreditAccount_IdempotentWhenAlreadyApplied() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 7500);

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(paymentCreditRepository.findByPaymentId(paymentId))
                .thenReturn(Optional.of(new PaymentCredit(paymentId, accountId, 2500L)));

        Account result = accountService.creditAccount(accountId, paymentId, 2500L, "INR");

        assertEquals(7500L, result.getBalance());
        verify(accountRepository, never()).save(any(Account.class));
        verify(paymentCreditRepository, never()).save(any(PaymentCredit.class));
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("creditAccount: rejects re-applying a credit that was already reversed")
    void testCreditAccount_RejectsReapplyAfterReversal() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 5000);
        PaymentCredit reversed = new PaymentCredit(paymentId, accountId, 2500L);
        reversed.reverse();

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(paymentCreditRepository.findByPaymentId(paymentId)).thenReturn(Optional.of(reversed));

        PayFlowException ex = assertThrows(PayFlowException.class,
                () -> accountService.creditAccount(accountId, paymentId, 2500L, "INR"));

        assertEquals(ErrorCode.CONFLICT, ex.getCode());
        assertEquals(5000L, account.getBalance());
    }

    @Test
    @DisplayName("creditAccount: rejects a different amount for a payment that already credited")
    void testCreditAccount_RejectsMismatchedRepeat() {
        Account account = new Account(accountId, ownerId, AccountType.USER, "INR", 7500);

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(paymentCreditRepository.findByPaymentId(paymentId))
                .thenReturn(Optional.of(new PaymentCredit(paymentId, accountId, 2500L)));

        PayFlowException ex = assertThrows(PayFlowException.class,
                () -> accountService.creditAccount(accountId, paymentId, 9999L, "INR"));

        assertEquals(ErrorCode.CONFLICT, ex.getCode());
    }

    @Test
    @DisplayName("reverseCredit: takes back an applied credit and marks it REVERSED")
    void testReverseCredit_Success() {
        Account account = new Account(accountId, ownerId, AccountType.MERCHANT, "INR", 7500);
        PaymentCredit credit = new PaymentCredit(paymentId, accountId, 2500L);

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(paymentCreditRepository.findByPaymentId(paymentId)).thenReturn(Optional.of(credit));
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Account result = accountService.reverseCredit(accountId, paymentId);

        assertEquals(5000L, result.getBalance());
        assertEquals(CreditStatus.REVERSED, credit.getStatus());
        verify(paymentCreditRepository).save(credit);
        verify(outboxWriter).insertEvent(eq("account"), eq(accountId.toString()), eq("CreditReversed"), any());
    }

    @Test
    @DisplayName("reverseCredit: no-op when the payment never credited the account")
    void testReverseCredit_NoOpWhenNeverCredited() {
        Account account = new Account(accountId, ownerId, AccountType.MERCHANT, "INR", 5000);

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(paymentCreditRepository.findByPaymentId(paymentId)).thenReturn(Optional.empty());

        Account result = accountService.reverseCredit(accountId, paymentId);

        assertEquals(5000L, result.getBalance());
        verify(accountRepository, never()).save(any(Account.class));
        verify(outboxWriter, never()).insertEvent(any(), any(), any(), any());
    }

    @Test
    @DisplayName("reverseCredit: no-op when the credit is already reversed")
    void testReverseCredit_NoOpWhenAlreadyReversed() {
        Account account = new Account(accountId, ownerId, AccountType.MERCHANT, "INR", 5000);
        PaymentCredit reversed = new PaymentCredit(paymentId, accountId, 2500L);
        reversed.reverse();

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(paymentCreditRepository.findByPaymentId(paymentId)).thenReturn(Optional.of(reversed));

        Account result = accountService.reverseCredit(accountId, paymentId);

        assertEquals(5000L, result.getBalance());
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    @DisplayName("reverseCredit: refuses to drive the balance negative when the funds were already spent")
    void testReverseCredit_InsufficientFunds() {
        Account account = new Account(accountId, ownerId, AccountType.MERCHANT, "INR", 1000);
        PaymentCredit credit = new PaymentCredit(paymentId, accountId, 2500L);

        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(paymentCreditRepository.findByPaymentId(paymentId)).thenReturn(Optional.of(credit));

        PayFlowException ex = assertThrows(PayFlowException.class,
                () -> accountService.reverseCredit(accountId, paymentId));

        assertEquals(ErrorCode.INSUFFICIENT_FUNDS, ex.getCode());
        assertEquals(1000L, account.getBalance());
        assertEquals(CreditStatus.APPLIED, credit.getStatus());
    }
}
