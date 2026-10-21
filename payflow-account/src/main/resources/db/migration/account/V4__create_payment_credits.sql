-- One row per payment that credited an account. Makes CreditAccount idempotent (a saga
-- retry or recovery run must not credit twice) and tells ReverseCredit what to undo.
DO $$ BEGIN
    CREATE TYPE credit_status AS ENUM ('APPLIED', 'REVERSED');
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

CREATE TABLE IF NOT EXISTS payment_credits (
    payment_id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES accounts(id),
    amount     BIGINT NOT NULL CHECK (amount > 0),
    status     credit_status NOT NULL DEFAULT 'APPLIED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_payment_credits_account ON payment_credits (account_id);
