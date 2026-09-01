package com.payflow.account.usecase;

import com.payflow.account.domain.Account;

import java.util.Objects;

/**
 * Value object encapsulating an Account along with its computed available balance
 * and currently active holds.
 *
 * @param account          the underlying Account entity
 * @param availableBalance spendable balance (balance - activeHolds)
 * @param activeHolds      sum of active, unexpired holds on the account
 */
public record AccountWithBalance(
        Account account,
        long availableBalance,
        long activeHolds
) {
    public AccountWithBalance {
        Objects.requireNonNull(account, "account must not be null");
        if (activeHolds < 0) {
            throw new IllegalArgumentException("activeHolds cannot be negative");
        }
    }
}
