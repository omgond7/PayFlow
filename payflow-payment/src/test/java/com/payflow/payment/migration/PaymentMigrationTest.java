package com.payflow.payment.migration;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PaymentMigrationTest {

    @Test
    void testV1MigrationScriptContainsAllRequiredSchemasAndConstraints() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/payment/V1__create_payments.sql");
        assertTrue(resource.exists(), "V1__create_payments.sql must exist in db/migration/payment/");

        String sql = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertNotNull(sql);
        assertFalse(sql.isBlank());

        // Verify all 10 payment status enum values
        List<String> requiredStatuses = List.of(
                "CREATED", "VALIDATING", "HOLDING", "DEBITING", "CREDITING",
                "CONFIRMING", "COMPLETED", "FAILED", "COMPENSATING", "COMPENSATED"
        );
        for (String status : requiredStatuses) {
            assertTrue(sql.contains("'" + status + "'"), "V1 must contain payment_status: " + status);
        }

        // Verify constraints and table definitions
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS payments"), "V1 must create payments table");
        assertTrue(sql.contains("idempotency_key   VARCHAR(255) UNIQUE NOT NULL"), "V1 must have UNIQUE idempotency_key");
        assertTrue(sql.contains("CHECK (amount > 0)"), "V1 must have amount > 0 check constraint");
        assertTrue(sql.contains("version           INT NOT NULL DEFAULT 1"), "V1 must have optimistic locking version column");

        // Verify indexes
        assertTrue(sql.contains("idx_payments_status"), "V1 must create status index");
        assertTrue(sql.contains("idx_payments_source"), "V1 must create source_account index");
        assertTrue(sql.contains("idx_payments_dest"), "V1 must create dest_account index");
        assertTrue(sql.contains("idx_payments_created"), "V1 must create created_at index");
    }

    @Test
    void testV2MigrationScriptContainsSagaStepsAndForeignKey() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/payment/V2__create_saga_steps.sql");
        assertTrue(resource.exists(), "V2__create_saga_steps.sql must exist in db/migration/payment/");

        String sql = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertNotNull(sql);

        // Verify saga step enum values
        List<String> sagaStatuses = List.of(
                "PENDING", "EXECUTING", "COMPLETED", "FAILED", "COMPENSATING", "COMPENSATED"
        );
        for (String status : sagaStatuses) {
            assertTrue(sql.contains("'" + status + "'"), "V2 must contain saga_step_status: " + status);
        }

        // Verify table and foreign key
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS saga_steps"), "V2 must create saga_steps table");
        assertTrue(sql.contains("payment_id    UUID NOT NULL REFERENCES payments(id)"), "V2 must reference payments(id)");
        assertTrue(sql.contains("idx_saga_steps_payment"), "V2 must create index on payment_id");
    }

    @Test
    void testV3MigrationScriptContainsOutboxEventsAndPartialIndex() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/payment/V3__create_outbox.sql");
        assertTrue(resource.exists(), "V3__create_outbox.sql must exist in db/migration/payment/");

        String sql = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertNotNull(sql);

        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS outbox_events"), "V3 must create outbox_events table");
        assertTrue(sql.contains("payload        JSONB NOT NULL"), "V3 must have JSONB payload column");
        assertTrue(sql.contains("idx_outbox_unpublished"), "V3 must create index for unpublished events");
        assertTrue(sql.contains("WHERE published_at IS NULL"), "V3 must define partial index where published_at IS NULL");
    }

    @Test
    void testV4MigrationScriptContainsDeadLetterQueueAndIndexes() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/payment/V4__create_dead_letter_queue.sql");
        assertTrue(resource.exists(), "V4__create_dead_letter_queue.sql must exist in db/migration/payment/");

        String sql = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertNotNull(sql);

        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS dead_letter_queue"), "V4 must create dead_letter_queue table");
        assertTrue(sql.contains("payload        JSONB NOT NULL"), "V4 must have JSONB payload column");
        assertTrue(sql.contains("error_msg      TEXT NOT NULL"), "V4 must have error_msg column");
        assertTrue(sql.contains("idx_dlq_topic"), "V4 must create index on topic");
        assertTrue(sql.contains("idx_dlq_unprocessed"), "V4 must create partial index on unprocessed messages");
        assertTrue(sql.contains("WHERE reprocessed_at IS NULL"), "V4 must define partial index where reprocessed_at IS NULL");
    }
}
