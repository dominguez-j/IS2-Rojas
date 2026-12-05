CREATE TABLE push_permission_generation_jobs (
    operation_key VARCHAR(160) PRIMARY KEY,
    request_id UUID NOT NULL UNIQUE,
    phase VARCHAR(16) NOT NULL CHECK (phase IN ('allocate', 'activate', 'query')),
    generation BIGINT,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    lease_token UUID,
    lease_until TIMESTAMPTZ,
    completed_at TIMESTAMPTZ
);
CREATE INDEX ix_push_permission_generation_jobs_due
    ON push_permission_generation_jobs (next_attempt_at) WHERE completed_at IS NULL;
