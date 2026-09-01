package com.payflow.account.config;

import com.payflow.account.domain.Account;
import com.payflow.account.domain.AccountType;
import com.payflow.account.port.AccountRepository;
import com.payflow.account.usecase.AccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AccountDataSeederTest {

    @Mock
    private AccountService accountService;

    @Mock
    private AccountRepository accountRepository;

    private AccountDataSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new AccountDataSeeder(accountService, accountRepository, true);
    }

    @Test
    @DisplayName("run: creates Alice, Bob, and System accounts on a clean database")
    void testRun_CreatesAllThreeAccounts() {
        when(accountRepository.findByOwnerIdAndCurrencyAndAccountType(any(UUID.class), anyString(), any(AccountType.class)))
                .thenReturn(Optional.empty());

        Account systemAcc = new Account(UUID.randomUUID(), AccountDataSeeder.SYSTEM_OWNER_ID, AccountType.SYSTEM, "INR", AccountDataSeeder.SYSTEM_INITIAL_BALANCE);
        Account aliceAcc = new Account(UUID.randomUUID(), AccountDataSeeder.ALICE_OWNER_ID, AccountType.USER, "INR", AccountDataSeeder.ALICE_INITIAL_BALANCE);
        Account bobAcc = new Account(UUID.randomUUID(), AccountDataSeeder.BOB_OWNER_ID, AccountType.USER, "INR", AccountDataSeeder.BOB_INITIAL_BALANCE);

        when(accountService.createAccount(eq(AccountDataSeeder.SYSTEM_OWNER_ID), eq(AccountType.SYSTEM), eq("INR"), eq(AccountDataSeeder.SYSTEM_INITIAL_BALANCE)))
                .thenReturn(systemAcc);
        when(accountService.createAccount(eq(AccountDataSeeder.ALICE_OWNER_ID), eq(AccountType.USER), eq("INR"), eq(AccountDataSeeder.ALICE_INITIAL_BALANCE)))
                .thenReturn(aliceAcc);
        when(accountService.createAccount(eq(AccountDataSeeder.BOB_OWNER_ID), eq(AccountType.USER), eq("INR"), eq(AccountDataSeeder.BOB_INITIAL_BALANCE)))
                .thenReturn(bobAcc);

        seeder.run();

        verify(accountService, times(3)).createAccount(any(UUID.class), any(AccountType.class), anyString(), anyLong());
        verify(accountService).createAccount(AccountDataSeeder.SYSTEM_OWNER_ID, AccountType.SYSTEM, "INR", AccountDataSeeder.SYSTEM_INITIAL_BALANCE);
        verify(accountService).createAccount(AccountDataSeeder.ALICE_OWNER_ID, AccountType.USER, "INR", AccountDataSeeder.ALICE_INITIAL_BALANCE);
        verify(accountService).createAccount(AccountDataSeeder.BOB_OWNER_ID, AccountType.USER, "INR", AccountDataSeeder.BOB_INITIAL_BALANCE);
    }

    @Test
    @DisplayName("run: skips creation if accounts already exist (Idempotency)")
    void testRun_IdempotentWhenAlreadyExists() {
        Account existingSystem = new Account(UUID.randomUUID(), AccountDataSeeder.SYSTEM_OWNER_ID, AccountType.SYSTEM, "INR", AccountDataSeeder.SYSTEM_INITIAL_BALANCE);
        Account existingAlice = new Account(UUID.randomUUID(), AccountDataSeeder.ALICE_OWNER_ID, AccountType.USER, "INR", AccountDataSeeder.ALICE_INITIAL_BALANCE);
        Account existingBob = new Account(UUID.randomUUID(), AccountDataSeeder.BOB_OWNER_ID, AccountType.USER, "INR", AccountDataSeeder.BOB_INITIAL_BALANCE);

        when(accountRepository.findByOwnerIdAndCurrencyAndAccountType(eq(AccountDataSeeder.SYSTEM_OWNER_ID), eq("INR"), eq(AccountType.SYSTEM)))
                .thenReturn(Optional.of(existingSystem));
        when(accountRepository.findByOwnerIdAndCurrencyAndAccountType(eq(AccountDataSeeder.ALICE_OWNER_ID), eq("INR"), eq(AccountType.USER)))
                .thenReturn(Optional.of(existingAlice));
        when(accountRepository.findByOwnerIdAndCurrencyAndAccountType(eq(AccountDataSeeder.BOB_OWNER_ID), eq("INR"), eq(AccountType.USER)))
                .thenReturn(Optional.of(existingBob));

        seeder.run();

        // Must NOT call createAccount when accounts already exist
        verify(accountService, never()).createAccount(any(UUID.class), any(AccountType.class), anyString(), anyLong());
    }

    @Test
    @DisplayName("run: does nothing when seedEnabled=false")
    void testRun_Disabled() {
        AccountDataSeeder disabledSeeder = new AccountDataSeeder(accountService, accountRepository, false);
        disabledSeeder.run();

        verify(accountRepository, never()).findByOwnerIdAndCurrencyAndAccountType(any(), any(), any());
        verify(accountService, never()).createAccount(any(), any(), any(), anyLong());
    }
}
