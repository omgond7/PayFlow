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
import com.payflow.common.error.PayFlowException;
import com.payflow.common.outbox.OutboxWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Core application use case service managing Accounts, Holds, Debits, Credits,
 * and transactional outbox events.
 */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);
    private static final Duration DEFAULT_HOLD_DURATION = Duration.ofMinutes(15);
    private static final String AGGREGATE_TYPE = "account";

    private final AccountRepository accountRepository;
    private final HoldRepository holdRepository;
    private final OutboxWriter outboxWriter;
    private final PaymentCreditRepository paymentCreditRepository;

    @Autowired
    public AccountService(
            AccountRepository accountRepository,
            HoldRepository holdRepository,
            OutboxWriter outboxWriter,
            PaymentCreditRepository paymentCreditRepository) {
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository must not be null");
        this.holdRepository = Objects.requireNonNull(holdRepository, "holdRepository must not be null");
        this.outboxWriter = Objects.requireNonNull(outboxWriter, "outboxWriter must not be null");
        this.paymentCreditRepository = Objects.requireNonNull(paymentCreditRepository, "paymentCreditRepository must not be null");
    }

    /**
     * Creates a new account with the given owner, type, currency, and initial balance.
     *
     * @param ownerId        UUID of the account owner
     * @param accountType    Type of account (e.g. USER, MERCHANT, SYSTEM)
     * @param currency       3-letter ISO-4217 currency code (e.g. INR)
     * @param initialBalance starting balance in minor units (cents/paise)
     * @return persisted Account entity
     */
    @Transactional
    public Account createAccount(UUID ownerId, AccountType accountType, String currency, long initialBalance) {
        if (ownerId == null) {
            throw PayFlowException.validation("ownerId must not be null");
        }
        if (currency == null || currency.trim().length() != 3) {
            throw PayFlowException.validation("currency must be a valid 3-character ISO code (e.g. INR)");
        }
        if (initialBalance < 0) {
            throw PayFlowException.validation("initialBalance cannot be negative");
        }

        String normalizedCurrency = currency.trim().toUpperCase();
        AccountType effectiveType = accountType != null ? accountType : AccountType.USER;

        Optional<Account> existing = accountRepository.findByOwnerIdAndCurrencyAndAccountType(
                ownerId, normalizedCurrency, effectiveType);
        if (existing.isPresent()) {
            throw PayFlowException.conflict(String.format(
                    "Account already exists for ownerId %s with currency %s and type %s",
                    ownerId, normalizedCurrency, effectiveType));
        }

        Account account = new Account(UUID.randomUUID(), ownerId, effectiveType, normalizedCurrency, initialBalance);
        Account savedAccount = accountRepository.save(account);

        Map<String, Object> eventPayload = Map.of(
                "accountId", savedAccount.getId().toString(),
                "ownerId", savedAccount.getOwnerId().toString(),
                "accountType", savedAccount.getAccountType().name(),
                "currency", savedAccount.getCurrency(),
                "initialBalance", savedAccount.getBalance(),
                "createdAt", savedAccount.getCreatedAt() != null ? savedAccount.getCreatedAt().toString() : Instant.now().toString()
        );
        outboxWriter.insertEvent(AGGREGATE_TYPE, savedAccount.getId().toString(), "AccountCreated", eventPayload);

        log.info("Created account {} for owner {} with balance {} {}",
                savedAccount.getId(), ownerId, initialBalance, normalizedCurrency);
        return savedAccount;
    }

    /**
     * Retrieves an account along with its computed available balance and active holds.
     *
     * @param accountId Account UUID
     * @return AccountWithBalance value object
     */
    @Transactional(readOnly = true)
    public AccountWithBalance getAccount(UUID accountId) {
        if (accountId == null) {
            throw PayFlowException.validation("accountId must not be null");
        }

        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> PayFlowException.notFound("Account not found: " + accountId));

        long activeHolds = holdRepository.sumActiveHolds(accountId);
        long availableBalance = account.availableBalance(activeHolds);

        return new AccountWithBalance(account, availableBalance, activeHolds);
    }

    /**
     * Reserves funds on an account for a pending payment transaction.
     * Acquires a pessimistic write lock to prevent race conditions during available balance verification.
     *
     * @param accountId    Account UUID
     * @param paymentId    Associated payment transaction UUID
     * @param amount       amount in minor currency units to hold
     * @param currency     currency code
     * @param holdDuration TTL for the hold
     * @return persisted Hold entity
     */
    @Transactional
    public Hold holdFunds(UUID accountId, UUID paymentId, long amount, String currency, Duration holdDuration) {
        if (accountId == null) {
            throw PayFlowException.validation("accountId must not be null");
        }
        if (paymentId == null) {
            throw PayFlowException.validation("paymentId must not be null");
        }
        if (amount <= 0) {
            throw PayFlowException.validation("Hold amount must be strictly positive");
        }
        if (currency == null || currency.trim().isEmpty()) {
            throw PayFlowException.validation("currency must not be blank");
        }

        String normalizedCurrency = currency.trim().toUpperCase();

        // Check for idempotent replay
        Optional<Hold> existingHold = holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE);
        if (existingHold.isPresent()) {
            Hold hold = existingHold.get();
            if (hold.getAccountId().equals(accountId) && hold.getAmount() == amount) {
                log.info("Idempotent hold replay for paymentId {} on account {}", paymentId, accountId);
                return hold;
            }
            throw PayFlowException.conflict(String.format(
                    "An active hold already exists for payment %s with mismatched account/amount", paymentId));
        }

        // Lock account for balance check and hold reservation
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> PayFlowException.notFound("Account not found: " + accountId));

        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw PayFlowException.conflict(String.format(
                    "Account %s is not active (current status: %s)", accountId, account.getStatus()));
        }

        if (!account.getCurrency().equalsIgnoreCase(normalizedCurrency)) {
            throw PayFlowException.validation(String.format(
                    "Currency mismatch for account %s: account currency is %s but requested %s",
                    accountId, account.getCurrency(), normalizedCurrency));
        }

        long activeHolds = holdRepository.sumActiveHolds(accountId);
        if (!account.canDebit(amount, activeHolds)) {
            long available = account.availableBalance(activeHolds);
            log.warn("Insufficient funds for account {}: balance={}, activeHolds={}, available={}, requested={}",
                    accountId, account.getBalance(), activeHolds, available, amount);
            throw PayFlowException.insufficientFunds(String.format(
                    "Insufficient available funds for account %s: available balance is %d %s but requested hold of %d %s",
                    accountId, available, account.getCurrency(), amount, normalizedCurrency));
        }

        Duration duration = holdDuration != null ? holdDuration : DEFAULT_HOLD_DURATION;
        Instant expiresAt = Instant.now().plus(duration);
        Hold hold = new Hold(UUID.randomUUID(), accountId, paymentId, amount, expiresAt);
        Hold savedHold = holdRepository.save(hold);

        Map<String, Object> eventPayload = Map.of(
                "holdId", savedHold.getId().toString(),
                "accountId", accountId.toString(),
                "paymentId", paymentId.toString(),
                "amount", amount,
                "currency", normalizedCurrency,
                "expiresAt", expiresAt.toString()
        );
        outboxWriter.insertEvent(AGGREGATE_TYPE, accountId.toString(), "FundsHeld", eventPayload);

        log.info("Reserved hold {} for payment {} of amount {} {} on account {}",
                savedHold.getId(), paymentId, amount, normalizedCurrency, accountId);
        return savedHold;
    }

    /**
     * Overload for {@link #holdFunds(UUID, UUID, long, String, Duration)} using the default 15-minute TTL.
     */
    @Transactional
    public Hold holdFunds(UUID accountId, UUID paymentId, long amount, String currency) {
        return holdFunds(accountId, paymentId, amount, currency, DEFAULT_HOLD_DURATION);
    }

    /**
     * Releases an active funds hold on an account (e.g. upon payment cancellation or failure).
     *
     * @param accountId Account UUID
     * @param paymentId Payment UUID
     * @return true if hold was released, false if no active hold was present
     */
    @Transactional
    public boolean releaseFunds(UUID accountId, UUID paymentId) {
        if (accountId == null) {
            throw PayFlowException.validation("accountId must not be null");
        }
        if (paymentId == null) {
            throw PayFlowException.validation("paymentId must not be null");
        }

        Optional<Hold> activeHold = holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE);
        if (activeHold.isEmpty()) {
            log.info("No active hold found to release for paymentId {} on account {}", paymentId, accountId);
            return false;
        }

        Hold hold = activeHold.get();
        if (!hold.getAccountId().equals(accountId)) {
            throw PayFlowException.validation(String.format(
                    "Hold %s belongs to account %s, not %s", hold.getId(), hold.getAccountId(), accountId));
        }

        hold.release();
        holdRepository.save(hold);

        Map<String, Object> eventPayload = Map.of(
                "holdId", hold.getId().toString(),
                "accountId", accountId.toString(),
                "paymentId", paymentId.toString(),
                "amount", hold.getAmount(),
                "releasedAt", Instant.now().toString()
        );
        outboxWriter.insertEvent(AGGREGATE_TYPE, accountId.toString(), "FundsReleased", eventPayload);

        log.info("Released hold {} for paymentId {} on account {}", hold.getId(), paymentId, accountId);
        return true;
    }

    /**
     * Debits an account atomically within a transaction.
     * If an active hold exists for this payment, the hold is captured and balance decremented.
     * If the hold was already captured, handles idempotently without double-debiting.
     *
     * @param accountId Account UUID
     * @param paymentId Payment UUID
     * @param amount    Amount to debit
     * @param currency  Currency code
     * @return updated Account entity
     */
    @Transactional
    public Account debitAccount(UUID accountId, UUID paymentId, long amount, String currency) {
        if (accountId == null) {
            throw PayFlowException.validation("accountId must not be null");
        }
        if (paymentId == null) {
            throw PayFlowException.validation("paymentId must not be null");
        }
        if (amount <= 0) {
            throw PayFlowException.validation("Debit amount must be strictly positive");
        }

        String normalizedCurrency = currency != null ? currency.trim().toUpperCase() : null;

        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> PayFlowException.notFound("Account not found: " + accountId));

        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw PayFlowException.conflict(String.format(
                    "Account %s is not active (status: %s)", accountId, account.getStatus()));
        }

        if (normalizedCurrency != null && !account.getCurrency().equalsIgnoreCase(normalizedCurrency)) {
            throw PayFlowException.validation(String.format(
                    "Currency mismatch for account %s: expected %s, got %s",
                    accountId, account.getCurrency(), normalizedCurrency));
        }

        // Check if hold was already captured (Idempotency)
        Optional<Hold> capturedHold = holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.CAPTURED);
        if (capturedHold.isPresent()) {
            log.info("Debit already executed and hold captured for paymentId {} on account {}", paymentId, accountId);
            return account;
        }

        // A released hold means the payment was compensated (or its debit reversed). A late retry of
        // the original debit must not take the money again.
        if (holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.RELEASED).isPresent()) {
            throw PayFlowException.conflict(String.format(
                    "Hold for payment %s was already released; refusing to debit account %s", paymentId, accountId));
        }

        Optional<Hold> activeHold = holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.ACTIVE);
        if (activeHold.isPresent()) {
            Hold hold = activeHold.get();
            if (!hold.getAccountId().equals(accountId)) {
                throw PayFlowException.validation(String.format(
                        "Hold %s belongs to account %s, not %s", hold.getId(), hold.getAccountId(), accountId));
            }
            hold.capture();
            holdRepository.save(hold);
        } else {
            // Direct debit without hold: check available balance
            long activeHolds = holdRepository.sumActiveHolds(accountId);
            if (!account.canDebit(amount, activeHolds)) {
                long available = account.availableBalance(activeHolds);
                throw PayFlowException.insufficientFunds(String.format(
                        "Insufficient funds for debit on account %s: available=%d, requested=%d",
                        accountId, available, amount));
            }
        }

        account.debit(amount);
        Account savedAccount = accountRepository.save(account);

        Map<String, Object> eventPayload = Map.of(
                "accountId", accountId.toString(),
                "paymentId", paymentId.toString(),
                "amount", amount,
                "newBalance", savedAccount.getBalance(),
                "currency", savedAccount.getCurrency(),
                "debitedAt", Instant.now().toString()
        );
        outboxWriter.insertEvent(AGGREGATE_TYPE, accountId.toString(), "AccountDebited", eventPayload);

        log.info("Debited {} {} from account {} for payment {}. New balance: {}",
                amount, savedAccount.getCurrency(), accountId, paymentId, savedAccount.getBalance());
        return savedAccount;
    }

    /**
     * Reverses a payment's debit (compensation step in payment sagas), at most once.
     *
     * <p>What was debited is defined by the payment's {@code CAPTURED} hold. Reversing credits that
     * amount back and moves the hold to {@code RELEASED}, which is the record that the refund happened.
     * The account row is locked first, so concurrent retries serialise on it and the second one finds
     * the hold already released.
     *
     * <ul>
     *   <li>{@code CAPTURED} hold: refund it, release the hold, emit {@code DebitReversed}.</li>
     *   <li>{@code RELEASED} hold: already reversed (or released before any debit). No-op.</li>
     *   <li>{@code ACTIVE} or {@code EXPIRED} hold: the debit never happened, so there is nothing to
     *       refund. No-op. Crediting here would create money.</li>
     *   <li>No hold at all: {@code NOT_FOUND}, since the amount cannot be determined.</li>
     * </ul>
     *
     * @param accountId Account UUID
     * @param paymentId Payment UUID
     * @return the Account entity, refunded if this call performed the reversal
     */
    @Transactional
    public Account reverseDebit(UUID accountId, UUID paymentId) {
        if (accountId == null) {
            throw PayFlowException.validation("accountId must not be null");
        }
        if (paymentId == null) {
            throw PayFlowException.validation("paymentId must not be null");
        }

        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> PayFlowException.notFound("Account not found: " + accountId));

        Optional<Hold> capturedHold = holdRepository.findByPaymentIdAndStatus(paymentId, HoldStatus.CAPTURED);
        if (capturedHold.isPresent()) {
            Hold hold = capturedHold.get();
            if (!hold.getAccountId().equals(accountId)) {
                throw PayFlowException.validation(String.format(
                        "Hold %s belongs to account %s, not %s", hold.getId(), hold.getAccountId(), accountId));
            }

            long amount = hold.getAmount();
            account.credit(amount);
            Account savedAccount = accountRepository.save(account);
            hold.release();
            holdRepository.save(hold);

            Map<String, Object> eventPayload = Map.of(
                    "accountId", accountId.toString(),
                    "paymentId", paymentId.toString(),
                    "amount", amount,
                    "newBalance", savedAccount.getBalance(),
                    "currency", savedAccount.getCurrency(),
                    "reversedAt", Instant.now().toString()
            );
            outboxWriter.insertEvent(AGGREGATE_TYPE, accountId.toString(), "DebitReversed", eventPayload);

            log.info("Reversed debit of {} {} on account {} for payment {}. New balance: {}",
                    amount, savedAccount.getCurrency(), accountId, paymentId, savedAccount.getBalance());
            return savedAccount;
        }

        for (HoldStatus status : List.of(HoldStatus.RELEASED, HoldStatus.ACTIVE, HoldStatus.EXPIRED)) {
            if (holdRepository.findByPaymentIdAndStatus(paymentId, status).isPresent()) {
                log.info("No captured debit to reverse for payment {} on account {} (hold is {})",
                        paymentId, accountId, status);
                return account;
            }
        }

        throw PayFlowException.notFound(String.format(
                "No hold record found for payment %s on account %s to determine reverse debit amount",
                paymentId, accountId));
    }

    /**
     * Credits the destination account of a payment, at most once per payment.
     *
     * <p>The account row is locked first, so concurrent retries serialise on it. A repeat call for a
     * credit that is already {@code APPLIED} returns the current account without crediting again, which
     * makes the saga's retry and recovery paths safe. Retrying a credit that was already reversed is
     * rejected: the payment has been compensated and must not be re-applied.
     *
     * @param accountId Account UUID
     * @param paymentId Payment UUID
     * @param amount    Amount to credit
     * @param currency  Currency code
     * @return updated Account entity
     */
    @Transactional
    public Account creditAccount(UUID accountId, UUID paymentId, long amount, String currency) {
        if (accountId == null) {
            throw PayFlowException.validation("accountId must not be null");
        }
        if (paymentId == null) {
            throw PayFlowException.validation("paymentId must not be null");
        }
        if (amount <= 0) {
            throw PayFlowException.validation("Credit amount must be strictly positive");
        }

        String normalizedCurrency = currency != null ? currency.trim().toUpperCase() : null;

        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> PayFlowException.notFound("Account not found: " + accountId));

        Optional<PaymentCredit> existing = paymentCreditRepository.findByPaymentId(paymentId);
        if (existing.isPresent()) {
            PaymentCredit credit = existing.get();
            if (!credit.getAccountId().equals(accountId) || credit.getAmount() != amount) {
                throw PayFlowException.conflict(String.format(
                        "Payment %s already credited account %s for %d; refusing a different credit",
                        paymentId, credit.getAccountId(), credit.getAmount()));
            }
            if (credit.getStatus() == CreditStatus.REVERSED) {
                throw PayFlowException.conflict(String.format(
                        "Credit for payment %s was already reversed and cannot be re-applied", paymentId));
            }
            log.info("Credit already applied for payment {} on account {}; returning current state", paymentId, accountId);
            return account;
        }

        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw PayFlowException.conflict(String.format(
                    "Account %s is not active (status: %s)", accountId, account.getStatus()));
        }

        if (normalizedCurrency != null && !account.getCurrency().equalsIgnoreCase(normalizedCurrency)) {
            throw PayFlowException.validation(String.format(
                    "Currency mismatch for account %s: expected %s, got %s",
                    accountId, account.getCurrency(), normalizedCurrency));
        }

        account.credit(amount);
        Account savedAccount = accountRepository.save(account);
        paymentCreditRepository.save(new PaymentCredit(paymentId, accountId, amount));

        Map<String, Object> eventPayload = Map.of(
                "accountId", accountId.toString(),
                "paymentId", paymentId.toString(),
                "amount", amount,
                "newBalance", savedAccount.getBalance(),
                "currency", savedAccount.getCurrency(),
                "creditedAt", Instant.now().toString()
        );
        outboxWriter.insertEvent(AGGREGATE_TYPE, accountId.toString(), "AccountCredited", eventPayload);

        log.info("Credited {} {} to account {} for payment {}. New balance: {}",
                amount, savedAccount.getCurrency(), accountId, paymentId, savedAccount.getBalance());
        return savedAccount;
    }

    /**
     * Compensates {@link #creditAccount}: takes back the amount credited for a payment.
     *
     * <p>Idempotent. If the payment never credited this account, or the credit is already reversed,
     * nothing changes. If the credited funds have since been spent the reversal fails with
     * {@code INSUFFICIENT_FUNDS} rather than driving the balance negative; the saga surfaces that as an
     * incomplete compensation for manual follow-up.
     *
     * @param accountId Account UUID
     * @param paymentId Payment UUID
     * @return updated Account entity
     */
    @Transactional
    public Account reverseCredit(UUID accountId, UUID paymentId) {
        if (accountId == null) {
            throw PayFlowException.validation("accountId must not be null");
        }
        if (paymentId == null) {
            throw PayFlowException.validation("paymentId must not be null");
        }

        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> PayFlowException.notFound("Account not found: " + accountId));

        Optional<PaymentCredit> existing = paymentCreditRepository.findByPaymentId(paymentId);
        if (existing.isEmpty() || !existing.get().getAccountId().equals(accountId)
                || existing.get().getStatus() == CreditStatus.REVERSED) {
            log.info("No applied credit to reverse for payment {} on account {}", paymentId, accountId);
            return account;
        }

        PaymentCredit credit = existing.get();
        long amount = credit.getAmount();
        if (account.getBalance() < amount) {
            throw PayFlowException.insufficientFunds(String.format(
                    "Cannot reverse credit of %d on account %s for payment %s: balance is only %d",
                    amount, accountId, paymentId, account.getBalance()));
        }

        account.debit(amount);
        Account savedAccount = accountRepository.save(account);
        credit.reverse();
        paymentCreditRepository.save(credit);

        Map<String, Object> eventPayload = Map.of(
                "accountId", accountId.toString(),
                "paymentId", paymentId.toString(),
                "amount", amount,
                "newBalance", savedAccount.getBalance(),
                "currency", savedAccount.getCurrency(),
                "reversedAt", Instant.now().toString()
        );
        outboxWriter.insertEvent(AGGREGATE_TYPE, accountId.toString(), "CreditReversed", eventPayload);

        log.info("Reversed credit of {} on account {} for payment {}. New balance: {}",
                amount, accountId, paymentId, savedAccount.getBalance());
        return savedAccount;
    }
}
