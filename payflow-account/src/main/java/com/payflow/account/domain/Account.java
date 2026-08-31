package com.payflow.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Account domain entity representing a ledger-backed account balance.
 */
@Entity
@Table(name = "accounts")
public class Account implements Persistable<UUID> {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 20)
    private AccountType accountType = AccountType.USER;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "INR";

    @Column(name = "balance", nullable = false)
    private long balance = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AccountStatus status = AccountStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version = 1;

    @Transient
    private boolean isNew = true;

    public Account() {
    }

    public Account(UUID id, UUID ownerId, AccountType accountType, String currency, long balance) {
        this.id = id != null ? id : UUID.randomUUID();
        this.ownerId = ownerId;
        this.accountType = accountType != null ? accountType : AccountType.USER;
        this.currency = currency != null ? currency : "INR";
        this.balance = balance;
        this.status = AccountStatus.ACTIVE;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
        this.version = 1;
        this.isNew = true;
    }

    @Override
    public boolean isNew() {
        return this.isNew;
    }

    @PostPersist
    @PostLoad
    protected void markNotNew() {
        this.isNew = false;
    }

    @PrePersist
    protected void onCreate() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.updatedAt == null) {
            this.updatedAt = Instant.now();
        }
        if (this.status == null) {
            this.status = AccountStatus.ACTIVE;
        }
        if (this.accountType == null) {
            this.accountType = AccountType.USER;
        }
        if (this.currency == null) {
            this.currency = "INR";
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    /**
     * Computes the balance available for deduction after accounting for active fund holds.
     *
     * @param activeHolds sum of currently active holds
     * @return available spendable balance
     */
    public long availableBalance(long activeHolds) {
        return this.balance - activeHolds;
    }

    /**
     * Evaluates if the account has sufficient available balance to satisfy a debit request.
     *
     * @param amount      requested debit amount
     * @param activeHolds sum of currently active holds
     * @return true if available balance >= amount, false otherwise
     */
    public boolean canDebit(long amount, long activeHolds) {
        if (this.status != AccountStatus.ACTIVE) {
            return false;
        }
        return availableBalance(activeHolds) >= amount;
    }

    public void credit(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("Credit amount must be non-negative");
        }
        this.balance += amount;
    }

    public void debit(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("Debit amount must be non-negative");
        }
        this.balance -= amount;
    }

    // Getters and Setters

    @Override
    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(UUID ownerId) {
        this.ownerId = ownerId;
    }

    public AccountType getAccountType() {
        return accountType;
    }

    public void setAccountType(AccountType accountType) {
        this.accountType = accountType;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public long getBalance() {
        return balance;
    }

    public void setBalance(long balance) {
        this.balance = balance;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public void setStatus(AccountStatus status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Account account = (Account) o;
        return Objects.equals(id, account.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "Account{" +
                "id=" + id +
                ", ownerId=" + ownerId +
                ", accountType=" + accountType +
                ", currency='" + currency + '\'' +
                ", balance=" + balance +
                ", status=" + status +
                ", version=" + version +
                '}';
    }
}
