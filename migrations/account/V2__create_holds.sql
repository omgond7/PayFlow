DO $$ BEGIN
    CREATE TYPE hold_status AS ENUM ('ACTIVE', 'CAPTURED', 'RELEASED', 'EXPIRED');
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

CREATE TABLE IF NOT EXISTS holds (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id UUID NOT NULL REFERENCES accounts(id),
    payment_id UUID NOT NULL,
    amount     BIGINT NOT NULL CHECK (amount > 0),
    status     hold_status NOT NULL DEFAULT 'ACTIVE',
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_holds_account ON holds (account_id);
CREATE INDEX IF NOT EXISTS idx_holds_payment ON holds (payment_id);
CREATE INDEX IF NOT EXISTS idx_holds_expires ON holds (expires_at) WHERE status = 'ACTIVE';
