CREATE TABLE upload_control (
    upload_id UUID PRIMARY KEY,
    source_bucket TEXT NOT NULL,
    source_object TEXT NOT NULL,
    source_generation BIGINT NOT NULL CHECK (source_generation > 0),
    deletion_requested_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (source_bucket, source_object, source_generation)
);

CREATE TABLE promotion (
    promotion_id UUID PRIMARY KEY,
    upload_id UUID NOT NULL REFERENCES upload_control(upload_id),
    destination_bucket TEXT NOT NULL,
    destination_object TEXT NOT NULL,
    destination_generation BIGINT CHECK (destination_generation > 0),
    state TEXT NOT NULL DEFAULT 'UNCERTAIN' CHECK (state IN ('UNCERTAIN', 'COPIED', 'NOT_COPIED', 'CLEANED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX promotion_uncertain ON promotion(upload_id, created_at) WHERE state = 'UNCERTAIN';

CREATE TABLE deletion_request (
    deletion_id UUID PRIMARY KEY,
    upload_id UUID NOT NULL UNIQUE REFERENCES upload_control(upload_id),
    latest_request_no BIGINT NOT NULL CHECK (latest_request_no > 0),
    not_before TIMESTAMPTZ NOT NULL,
    scope JSONB NOT NULL CHECK (jsonb_typeof(scope) = 'array'),
    state TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (state IN ('ACTIVE', 'EXHAUSTED', 'COMPLETED')),
    completed_at TIMESTAMPTZ,
    CHECK ((state = 'COMPLETED') = (completed_at IS NOT NULL))
);

CREATE TABLE inbox (
    operation_key TEXT PRIMARY KEY,
    event_id TEXT NOT NULL,
    payload_hash TEXT NOT NULL,
    state TEXT NOT NULL CHECK (state IN ('ADMITTED', 'COMPLETED', 'FAILED', 'CANCELLED')),
    technical_failures INTEGER NOT NULL DEFAULT 0 CHECK (technical_failures BETWEEN 0 AND 5),
    result JSONB,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE outbox (
    event_id UUID PRIMARY KEY,
    result_key TEXT NOT NULL UNIQUE,
    event_type TEXT NOT NULL,
    exchange_name TEXT NOT NULL,
    routing_key TEXT NOT NULL,
    payload JSONB NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    state TEXT NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'SENT', 'EXHAUSTED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at TIMESTAMPTZ,
    CHECK ((state = 'SENT') = (sent_at IS NOT NULL))
);

CREATE TABLE worker_task (
    task_id UUID PRIMARY KEY,
    task_key TEXT NOT NULL UNIQUE,
    kind TEXT NOT NULL CHECK (kind IN ('DELETE', 'RECONCILE', 'PUBLISH_OUTBOX')),
    payload JSONB NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    scheduled_at TIMESTAMPTZ NOT NULL,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    state TEXT NOT NULL DEFAULT 'READY' CHECK (state IN ('READY', 'RUNNING', 'COMPLETED', 'EXHAUSTED')),
    technical_failures INTEGER NOT NULL DEFAULT 0 CHECK (technical_failures BETWEEN 0 AND 5),
    last_failure_at TIMESTAMPTZ,
    lease_token UUID,
    lease_owner TEXT,
    lease_until TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (next_attempt_at >= scheduled_at),
    CHECK ((state = 'RUNNING') = (lease_token IS NOT NULL AND lease_owner IS NOT NULL AND lease_until IS NOT NULL)),
    CHECK (state = 'RUNNING' OR (lease_token IS NULL AND lease_owner IS NULL AND lease_until IS NULL))
);
CREATE INDEX worker_task_ready ON worker_task(kind, next_attempt_at, task_id) WHERE state = 'READY';
CREATE INDEX worker_task_expired ON worker_task(kind, lease_until, task_id) WHERE state = 'RUNNING';
