package com.payflow.reconciler;

import com.payflow.reconciler.service.ReconciliationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:payflow_reconciler_test;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "payflow.reconciliation.cron=0 */5 * * * *"
})
public class ReconcilerApplicationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ReconciliationService reconciliationService;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS payments (
                id UUID PRIMARY KEY,
                amount BIGINT NOT NULL,
                currency VARCHAR(3) NOT NULL,
                source_account_id UUID NOT NULL,
                dest_account_id UUID NOT NULL,
                status VARCHAR(50) NOT NULL,
                completed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            );
        """);

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS ledger_transactions (
                id UUID PRIMARY KEY,
                payment_id UUID NOT NULL,
                idempotency_key VARCHAR(255) NOT NULL
            );
        """);

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS ledger_entries (
                id BIGSERIAL PRIMARY KEY,
                transaction_id UUID NOT NULL,
                account_id UUID NOT NULL,
                amount BIGINT NOT NULL,
                currency VARCHAR(3) NOT NULL,
                balance_after BIGINT NOT NULL
            );
        """);

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS outbox_events (
                id BIGSERIAL PRIMARY KEY,
                aggregate_type VARCHAR(100) NOT NULL,
                aggregate_id VARCHAR(100) NOT NULL,
                event_type VARCHAR(100) NOT NULL,
                payload VARCHAR(2000) NOT NULL
            );
        """);

        jdbcTemplate.execute("DELETE FROM ledger_entries");
        jdbcTemplate.execute("DELETE FROM ledger_transactions");
        jdbcTemplate.execute("DELETE FROM outbox_events");
        jdbcTemplate.execute("DELETE FROM payments");
    }

    @Test
    @DisplayName("Should run reconciliation via REST API and expose metrics via Prometheus endpoint")
    void testReconciliationAndPrometheusEndpoint() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        UUID ledgerTxnId = UUID.randomUUID();
        long amount = 10000L;

        jdbcTemplate.update(
                "INSERT INTO payments (id, amount, currency, source_account_id, dest_account_id, status) VALUES (?, ?, 'INR', ?, ?, 'COMPLETED')",
                paymentId, amount, sourceAccountId, destAccountId
        );
        jdbcTemplate.update(
                "INSERT INTO ledger_transactions (id, payment_id, idempotency_key) VALUES (?, ?, ?)",
                ledgerTxnId, paymentId, UUID.randomUUID().toString()
        );
        jdbcTemplate.update(
                "INSERT INTO ledger_entries (transaction_id, account_id, amount, currency, balance_after) VALUES (?, ?, ?, 'INR', 90000)",
                ledgerTxnId, sourceAccountId, -amount
        );
        jdbcTemplate.update(
                "INSERT INTO ledger_entries (transaction_id, account_id, amount, currency, balance_after) VALUES (?, ?, ?, 'INR', 110000)",
                ledgerTxnId, destAccountId, amount
        );
        jdbcTemplate.update(
                "INSERT INTO outbox_events (aggregate_type, aggregate_id, event_type, payload) VALUES (?, ?, ?, '{}')",
                "payment", paymentId.toString(), "payment.completed"
        );

        // Trigger reconciliation via REST
        mockMvc.perform(post("/api/v1/reconciliation/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedCount").value(1))
                .andExpect(jsonPath("$.mismatchCount").value(0))
                .andExpect(jsonPath("$.mismatches").isEmpty());

        // Query last report
        mockMvc.perform(get("/api/v1/reconciliation/last-report"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedCount").value(1))
                .andExpect(jsonPath("$.mismatchCount").value(0));

        // Verify /actuator/prometheus exposes reconciliation metrics
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("payflow_reconciliation_mismatch_count")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("payflow_reconciliation_checked_total")));
    }
}
