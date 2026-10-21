package com.payflow.ledger.migration;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class LedgerMigrationTest {

    @Test
    void testV1MigrationScriptContainsTransactionsAndEntries() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/ledger/V1__create_ledger.sql");
        assertTrue(resource.exists(), "V1__create_ledger.sql must exist in db/migration/ledger/");

        String sql = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertNotNull(sql);
        assertFalse(sql.isBlank());

        // Verify ledger transactions
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS ledger_transactions"), "V1 must create ledger_transactions");
        assertTrue(sql.contains("idempotency_key VARCHAR(255) UNIQUE NOT NULL"), "V1 must enforce UNIQUE idempotency_key");
        assertTrue(sql.contains("payment_id      UUID NOT NULL"), "V1 must have payment_id in ledger_transactions");

        // Verify ledger entries
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS ledger_entries"), "V1 must create ledger_entries");
        assertTrue(sql.contains("transaction_id UUID NOT NULL REFERENCES ledger_transactions(id)"),
                "V1 must reference ledger_transactions(id)");
        assertTrue(sql.contains("amount         BIGINT NOT NULL"), "V1 must have amount as BIGINT");
        // Ensure no CHECK (amount > 0) so negative values are allowed for debits/credits
        assertFalse(sql.contains("CHECK (amount > 0)"), "V1 ledger_entries must allow negative values");
        assertTrue(sql.contains("balance_after  BIGINT NOT NULL"), "V1 must have balance_after for point-in-time queries");

        // Verify indexes
        assertTrue(sql.contains("idx_ledger_entries_account_time ON ledger_entries (account_id, created_at DESC)"),
                "V1 must create descending index on (account_id, created_at DESC)");
        assertTrue(sql.contains("idx_ledger_entries_txn ON ledger_entries (transaction_id)"),
                "V1 must index transaction_id");
        assertTrue(sql.contains("idx_ledger_txn_payment ON ledger_transactions (payment_id)"),
                "V1 must index payment_id");

        // Verify append-only property: No UPDATE or DELETE
        String upperSql = sql.toUpperCase();
        assertFalse(upperSql.contains("UPDATE "), "Ledger migration must be append-only and contain no UPDATE statements");
        assertFalse(upperSql.contains("DELETE "), "Ledger migration must be append-only and contain no DELETE statements");
    }

    @Test
    void testV2MigrationScriptContainsOutboxEventsTable() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/ledger/V2__create_outbox.sql");
        assertTrue(resource.exists(), "V2__create_outbox.sql must exist in db/migration/ledger/");

        String sql = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertNotNull(sql);

        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS outbox_events"), "V2 must create outbox_events table");
        assertTrue(sql.contains("payload        JSONB NOT NULL"), "V2 must have JSONB payload column");
        assertTrue(sql.contains("idx_outbox_unpublished"), "V2 must create index on unpublished outbox events");
    }
}
