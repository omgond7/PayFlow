package com.payflow.account.config;

import com.payflow.account.domain.Account;
import com.payflow.account.domain.AccountType;
import com.payflow.account.port.AccountRepository;
import com.payflow.account.usecase.AccountService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Task 47: Command-line runner to seed baseline demo/test accounts into PayFlow.
 * Enforces strict idempotency: skips account creation if already present.
 */
@Component
@Order(10)
public class AccountDataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AccountDataSeeder.class);

    public static final UUID ALICE_OWNER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    public static final UUID BOB_OWNER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    public static final UUID SYSTEM_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    public static final String DEFAULT_CURRENCY = "INR";
    public static final long ALICE_INITIAL_BALANCE = 1000000L;       // 10,000.00 INR
    public static final long BOB_INITIAL_BALANCE = 500000L;          // 5,000.00 INR
    public static final long SYSTEM_INITIAL_BALANCE = 10000000000L;  // 100,000,000.00 INR

    private final AccountService accountService;
    private final AccountRepository accountRepository;
    private final boolean seedEnabled;

    @Autowired
    public AccountDataSeeder(
            AccountService accountService,
            AccountRepository accountRepository,
            @Value("${payflow.seed.enabled:true}") boolean seedEnabled) {
        this.accountService = Objects.requireNonNull(accountService, "accountService must not be null");
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository must not be null");
        this.seedEnabled = seedEnabled;
    }

    @Override
    public void run(String... args) {
        if (!seedEnabled) {
            log.info("Account seeding is disabled (payflow.seed.enabled=false). Skipping.");
            return;
        }

        log.info("Starting idempotent account test data seeding...");

        seedAccountIfNotExists("System Reserve", SYSTEM_OWNER_ID, AccountType.SYSTEM, DEFAULT_CURRENCY, SYSTEM_INITIAL_BALANCE);
        seedAccountIfNotExists("Alice", ALICE_OWNER_ID, AccountType.USER, DEFAULT_CURRENCY, ALICE_INITIAL_BALANCE);
        seedAccountIfNotExists("Bob", BOB_OWNER_ID, AccountType.USER, DEFAULT_CURRENCY, BOB_INITIAL_BALANCE);

        log.info("Account seeding completed successfully.");
    }

    /**
     * Seeds an account if it does not already exist in the database.
     *
     * @param label       Human-readable account label for logging
     * @param ownerId     Deterministic owner UUID
     * @param accountType AccountType enum
     * @param currency    3-letter ISO currency code
     * @param balance     Initial balance in minor currency units
     * @return Existing or newly created Account entity
     */
    public Account seedAccountIfNotExists(String label, UUID ownerId, AccountType accountType, String currency, long balance) {
        Optional<Account> existing = accountRepository.findByOwnerIdAndCurrencyAndAccountType(ownerId, currency, accountType);
        if (existing.isPresent()) {
            Account account = existing.get();
            log.info("[IDEMPOTENT] Account for '{}' (ownerId: {}) already exists with ID {} and balance {} {}",
                    label, ownerId, account.getId(), account.getBalance(), account.getCurrency());
            return account;
        }

        try {
            Account created = accountService.createAccount(ownerId, accountType, currency, balance);
            log.info("[SEEDED] Successfully created account for '{}' (ownerId: {}) with ID {} and initial balance {} {}",
                    label, ownerId, created.getId(), created.getBalance(), created.getCurrency());
            return created;
        } catch (Exception e) {
            log.warn("Failed to create seed account for '{}' (might have been created concurrently): {}", label, e.getMessage());
            return accountRepository.findByOwnerIdAndCurrencyAndAccountType(ownerId, currency, accountType)
                    .orElseThrow(() -> new RuntimeException("Account creation and concurrent lookup failed for " + label, e));
        }
    }
}
