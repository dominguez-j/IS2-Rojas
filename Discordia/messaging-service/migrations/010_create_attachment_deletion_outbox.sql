CREATE TABLE IF NOT EXISTS attachment_deletion_outbox (
    deletion_id UUID PRIMARY KEY,
    message_id UUID NOT NULL UNIQUE,
    upload_id UUID NOT NULL UNIQUE,
    actor_id VARCHAR(22) NOT NULL,
    scope_type VARCHAR(16) NOT NULL CHECK (scope_type IN ('channel', 'dm')),
    scope_id UUID NOT NULL,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    dispatch_token UUID,
    confirmed_at TIMESTAMPTZ,
    result VARCHAR(12) CHECK (result IN ('COMPLETED', 'FAILED'))
);

CREATE INDEX IF NOT EXISTS attachment_deletion_outbox_pending_idx
    ON attachment_deletion_outbox (next_attempt_at, deletion_id) WHERE result IS NULL;

CREATE TABLE IF NOT EXISTS attachment_deletion_recovery (
    id BOOLEAN PRIMARY KEY CHECK (id),
    next_run_at TIMESTAMPTZ NOT NULL
);

INSERT INTO attachment_deletion_recovery (id, next_run_at)
VALUES (TRUE, statement_timestamp()) ON CONFLICT (id) DO NOTHING;
