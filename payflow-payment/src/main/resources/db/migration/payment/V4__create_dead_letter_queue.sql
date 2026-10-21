CREATE TABLE IF NOT EXISTS dead_letter_queue (
    id             BIGSERIAL PRIMARY KEY,
    topic          VARCHAR(255) NOT NULL,
    msg_key        VARCHAR(255),
    payload        JSONB NOT NULL,
    error_msg      TEXT NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reprocessed_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_dlq_topic ON dead_letter_queue (topic);
CREATE INDEX IF NOT EXISTS idx_dlq_unprocessed ON dead_letter_queue (id) WHERE reprocessed_at IS NULL;
