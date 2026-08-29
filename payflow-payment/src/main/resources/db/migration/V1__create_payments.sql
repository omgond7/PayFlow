DO $$ BEGIN
    CREATE TYPE payment_status AS ENUM (
        'CREATED', 'VALIDATING', 'HOLDING', 'DEBITING', 'CREDITING',
        'CONFIRMING', 'COMPLETED', 'FAILED', 'COMPENSATING', 'COMPENSATED'
    );
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

CREATE TABLE IF NOT EXISTS payments (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key   VARCHAR(255) UNIQUE NOT NULL,
    source_account_id UUID NOT NULL,
    dest_account_id   UUID NOT NULL,
    amount            BIGINT NOT NULL CHECK (amount > 0),
    currency          VARCHAR(3) NOT NULL DEFAULT 'INR',
    status            payment_status NOT NULL DEFAULT 'CREATED',
    description       TEXT,
    metadata          JSONB,
    error_message     TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at      TIMESTAMPTZ,
    version           INT NOT NULL DEFAULT 1
);

CREATE INDEX IF NOT EXISTS idx_payments_status ON payments (status);
CREATE INDEX IF NOT EXISTS idx_payments_source ON payments (source_account_id);
CREATE INDEX IF NOT EXISTS idx_payments_dest ON payments (dest_account_id);
CREATE INDEX IF NOT EXISTS idx_payments_created ON payments (created_at);
