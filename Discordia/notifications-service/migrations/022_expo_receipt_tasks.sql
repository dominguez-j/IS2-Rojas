CREATE TABLE IF NOT EXISTS expo_receipt_tasks (
    environment VARCHAR(64) NOT NULL,
    task_id UUID NOT NULL DEFAULT gen_random_uuid(),
    ticket_id VARCHAR(128) NOT NULL,
    destination_id UUID NOT NULL,
    generation UUID NOT NULL,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5),
    published_at TIMESTAMPTZ,
    lease_token UUID,
    lease_until TIMESTAMPTZ,
    outcome TEXT CHECK (outcome IN (
        'accepted', 'device_not_registered', 'failed', 'exhausted', 'expired'
    )),
    PRIMARY KEY (environment, task_id),
    UNIQUE (environment, ticket_id),
    CHECK ((lease_token IS NULL) = (lease_until IS NULL))
);

CREATE INDEX IF NOT EXISTS ix_expo_receipt_tasks_pending
    ON expo_receipt_tasks (environment, next_attempt_at, task_id)
    WHERE outcome IS NULL;

CREATE INDEX IF NOT EXISTS ix_expo_receipt_tasks_expiry
    ON expo_receipt_tasks (environment, expires_at);
