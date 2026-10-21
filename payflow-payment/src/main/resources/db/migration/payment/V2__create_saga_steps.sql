DO $$ BEGIN
    CREATE TYPE saga_step_status AS ENUM (
        'PENDING', 'EXECUTING', 'COMPLETED', 'FAILED', 'COMPENSATING', 'COMPENSATED'
    );
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

CREATE TABLE IF NOT EXISTS saga_steps (
    id            BIGSERIAL PRIMARY KEY,
    payment_id    UUID NOT NULL REFERENCES payments(id),
    step_name     VARCHAR(50) NOT NULL,
    step_order    INT NOT NULL,
    status        saga_step_status NOT NULL DEFAULT 'PENDING',
    started_at    TIMESTAMPTZ,
    completed_at  TIMESTAMPTZ,
    error_message TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    version       INT NOT NULL DEFAULT 1
);

CREATE INDEX IF NOT EXISTS idx_saga_steps_payment ON saga_steps (payment_id);
