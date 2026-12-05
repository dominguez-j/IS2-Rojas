CREATE TABLE push_permission_revisions (
    scope_kind VARCHAR(16) NOT NULL,
    scope_id VARCHAR(128) NOT NULL,
    revision BIGINT NOT NULL CHECK (revision > 0),
    PRIMARY KEY (scope_kind, scope_id)
);

CREATE TABLE push_permission_delivery_state (
    singleton BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (singleton),
    generation BIGINT NOT NULL CHECK (generation >= 1)
);
INSERT INTO push_permission_delivery_state VALUES (TRUE, 1);

CREATE TABLE push_permission_obligations (
    event_id UUID PRIMARY KEY,
    server_id UUID NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(64) NOT NULL,
    channel_ids JSONB NOT NULL,
    usernames JSONB NOT NULL,
    reader_revision BIGINT NOT NULL CHECK (reader_revision >= 0),
    membership_revisions JSONB NOT NULL,
    generation BIGINT NOT NULL CHECK (generation >= 1),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL,
    lease_token UUID,
    lease_until TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    exhausted_at TIMESTAMPTZ,
    last_error VARCHAR(128)
);
CREATE INDEX ix_push_permission_obligations_due
    ON push_permission_obligations (next_attempt_at, event_id) WHERE completed_at IS NULL AND exhausted_at IS NULL;
