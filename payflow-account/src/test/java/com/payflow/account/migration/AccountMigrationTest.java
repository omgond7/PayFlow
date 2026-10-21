package com.payflow.account.migration;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AccountMigrationTest {

    @Test
    void testV1MigrationScriptContainsAccountsAndUniqueIndex() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/account/V1__create_accounts.sql");
        assertTrue(resource.exists(), "V1__create_accounts.sql must exist in db/migration/account/");

        String sql = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertNotNull(sql);
        assertFalse(sql.isBlank());

        // Verify account_status enum values
        List<String> statuses = List.of("ACTIVE", "SUSPENDED", "CLOSED");
        for (String status : statuses) {
            assertTrue(sql.contains("'" + status + "'"), "V1 must contain account_status: " + status);
        }

        // Verify account_type enum values
        List<String> accountTypes = List.of("USER", "MERCHANT", "SYSTEM", "ESCROW");
        for (String type : accountTypes) {
            assertTrue(sql.contains("'" + type + "'"), "V1 must contain account_type: " + type);
        }

        // Verify columns and constraints
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS accounts"), "V1 must create accounts table");
        assertTrue(sql.contains("balance      BIGINT NOT NULL DEFAULT 0"), "V1 must have balance as BIGINT");
        assertTrue(sql.contains("version      INT NOT NULL DEFAULT 1"), "V1 must have optimistic locking version column");
        assertTrue(sql.contains("idx_accounts_owner_currency ON accounts (owner_id, currency, account_type)"),
                "V1 must have unique index on (owner_id, currency, account_type)");
    }

    @Test
    void testV2MigrationScriptContainsHoldsAndActiveExpiresPartialIndex() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/account/V2__create_holds.sql");
        assertTrue(resource.exists(), "V2__create_holds.sql must exist in db/migration/account/");

        String sql = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertNotNull(sql);

        // Verify hold_status enum values
        List<String> holdStatuses = List.of("ACTIVE", "CAPTURED", "RELEASED", "EXPIRED");
        for (String status : holdStatuses) {
            assertTrue(sql.contains("'" + status + "'"), "V2 must contain hold_status: " + status);
        }

        // Verify table, foreign key and constraints
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS holds"), "V2 must create holds table");
        assertTrue(sql.contains("account_id UUID NOT NULL REFERENCES accounts(id)"), "V2 must reference accounts(id)");
        assertTrue(sql.contains("CHECK (amount > 0)"), "V2 must enforce positive amount");
        assertTrue(sql.contains("expires_at TIMESTAMPTZ NOT NULL"), "V2 must have expires_at timestamp");

        // Verify partial index on active holds
        assertTrue(sql.contains("idx_holds_expires ON holds (expires_at) WHERE status = 'ACTIVE'"),
                "V2 must create partial index on active holds expiration");
    }

    @Test
    void testV3MigrationScriptContainsOutboxEventsTable() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/account/V3__create_outbox.sql");
        assertTrue(resource.exists(), "V3__create_outbox.sql must exist in db/migration/account/");

        String sql = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertNotNull(sql);

        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS outbox_events"), "V3 must create outbox_events table");
        assertTrue(sql.contains("payload        JSONB NOT NULL"), "V3 must have JSONB payload column");
        assertTrue(sql.contains("idx_outbox_unpublished"), "V3 must create index on unpublished outbox events");
    }

    @Test
    void testV4MigrationScriptCreatesPaymentCreditsTable() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/account/V4__create_payment_credits.sql");
        assertTrue(resource.exists(), "V4__create_payment_credits.sql must exist in db/migration/account/");

        String sql = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS payment_credits"), "V4 must create payment_credits table");
        assertTrue(sql.contains("payment_id UUID PRIMARY KEY"), "payment_id must be the primary key so a payment credits at most once");
        assertTrue(sql.contains("CHECK (amount > 0)"), "V4 must reject non-positive credit amounts");
        assertTrue(sql.contains("'APPLIED', 'REVERSED'"), "V4 must define the credit_status enum");
    }
}
